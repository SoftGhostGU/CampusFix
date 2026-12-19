package campus.service;

import campus.domain.Actor;
import campus.domain.OrderStatus;
import campus.domain.OrderImage;
import campus.domain.Priority;
import campus.dto.OrderForm;
import campus.dto.OrderChange;
import campus.exception.ApiException;
import campus.repository.OrderRepository;
import campus.repository.UserRepository;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import static campus.domain.OrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock UserRepository users;
    @Mock OrderRepository orders;
    @Mock ImageService images;
    @Mock NoticeService notices;
    @InjectMocks OrderService service;
    private final Actor admin = new Actor(3, true);
    private final Actor student = new Actor(1, false);
    private final OrderChange change = new OrderChange(2, null, "更换破损密封圈", 5, "及时");

    private void givenOrder(Actor actor, OrderStatus status, Long assignee) {
        when(users.actor("account")).thenReturn(actor);
        when(orders.state(actor, 12)).thenReturn(Optional.of(new OrderRepository.State(status, assignee)));
    }

    @Test
    void workflowDoesNotAllowSkippingOrReopening() {
        assertTrue(PENDING.canMoveTo(RETURNED));
        assertTrue(RETURNED.canMoveTo(PENDING));
        assertTrue(RETURNED.canMoveTo(CANCELED));
        assertFalse(RETURNED.canMoveTo(ASSIGNED));
        assertTrue(ASSIGNED.canMoveTo(ASSIGNED));
        assertTrue(PENDING.canMoveTo(CANCELED));
        assertTrue(PENDING.canMoveTo(ASSIGNED));
        assertTrue(ASSIGNED.canMoveTo(IN_PROGRESS));
        assertTrue(IN_PROGRESS.canMoveTo(COMPLETED));
        assertFalse(ASSIGNED.canMoveTo(COMPLETED));
        assertFalse(IN_PROGRESS.canMoveTo(CANCELED));
        for (var next : OrderStatus.values()) {
            assertFalse(COMPLETED.canMoveTo(next));
            assertFalse(CANCELED.canMoveTo(next));
        }
    }

    @Test
    void onlyAssigneeMayAccept() {
        givenOrder(admin, ASSIGNED, 4L);
        var error = assertThrows(ApiException.class, () -> service.change("account", 12, "accept", change));
        assertEquals(FORBIDDEN, error.status());
        verify(orders, never()).log(anyLong(), anyLong(), anyString(), anyString());
    }

    @Test
    void missingOrInvisibleOrderCannotBeChanged() {
        when(users.actor("account")).thenReturn(student);
        var error = assertThrows(ApiException.class, () -> service.change("account", 12, "cancel", change));
        assertEquals(NOT_FOUND, error.status());
    }

    @Test
    void failedVersionCheckDoesNotAddLog() {
        givenOrder(student, PENDING, null);
        when(orders.update(12, 2, PENDING, CANCELED, null, null)).thenReturn(false);
        var error = assertThrows(ApiException.class, () -> service.change("account", 12, "cancel", change));
        assertEquals(CONFLICT, error.status());
        verify(orders, never()).log(anyLong(), anyLong(), anyString(), anyString());
        verifyNoInteractions(notices);
    }

    @Test
    void completionUpdatesThenLogsAndReturnsFreshDetail() {
        givenOrder(admin, IN_PROGRESS, 3L);
        when(orders.update(12, 2, IN_PROGRESS, COMPLETED, 3L, change.resultDesc())).thenReturn(true);
        when(orders.detail(admin, 12)).thenReturn(Optional.of(Map.of("status", "COMPLETED")));
        assertEquals("COMPLETED", service.change("account", 12, "complete", change).get("status"));
        var sequence = inOrder(orders);
        sequence.verify(orders).update(12, 2, IN_PROGRESS, COMPLETED, 3L, change.resultDesc());
        sequence.verify(orders).log(12, 3, "complete", "已完成维修");
        sequence.verify(orders).detail(admin, 12);
    }

    @Test
    void duplicateReviewIsAConflict() {
        givenOrder(student, COMPLETED, 3L);
        when(orders.review(12, 1, 5, "及时")).thenReturn(false);
        var error = assertThrows(ApiException.class, () -> service.change("account", 12, "review", change));
        assertEquals(CONFLICT, error.status());
    }

    @Test
    void forgedImageTypeIsRejected() {
        var file = new org.springframework.mock.web.MockMultipartFile("image", "file.jpg", "image/jpeg", new byte[]{1, 2, 3});
        var error = assertThrows(ApiException.class, () -> new ImageService().decode(file));
        assertEquals(UNSUPPORTED_MEDIA_TYPE, error.status());
    }

    @Test
    void invalidPhotoCountIsRejectedBeforeDecoding() {
        var imageService = new ImageService();
        var file = new MockMultipartFile("image", new byte[]{1});
        for (var count : List.of(0, 6)) {
            var error = assertThrows(ApiException.class, () ->
                    imageService.decodeAll(java.util.Collections.nCopies(count, file)));
            assertEquals(BAD_REQUEST, error.status());
        }
    }

    @Test
    void completionSavesPhotosBeforePublishingNotice() {
        givenOrder(admin, IN_PROGRESS, 3L);
        List<MultipartFile> files = List.of(new MockMultipartFile("image", new byte[]{1}));
        var decoded = List.of(new OrderImage("image/jpeg", new byte[]{1}));
        when(images.decodeAll(files)).thenReturn(decoded);
        when(orders.update(12, 2, IN_PROGRESS, COMPLETED, 3L, change.resultDesc())).thenReturn(true);
        when(orders.detail(admin, 12)).thenReturn(Optional.of(Map.of("status", "COMPLETED")));
        service.change("account", 12, "complete", change, files);
        var sequence = inOrder(orders, notices);
        sequence.verify(orders).saveImages(12, "after", decoded);
        sequence.verify(orders).log(12, 3, "complete", "已完成维修");
        sequence.verify(notices).record(12, 3L, "complete");
    }

    @Test
    void legacySubmissionDefaultsToNormalAndRetryRequiresSamePhotoOrder() {
        var form = new OrderForm("12345678", "门窗", "闵行·第四教学楼", "201", "窗框雨天出现渗水", null, null);
        assertEquals(Priority.P2, form.priority());
        var one = new OrderImage("image/jpeg", new byte[]{1});
        var two = new OrderImage("image/jpeg", new byte[]{2});
        List<MultipartFile> files = List.of(new MockMultipartFile("image", one.content()),
                new MockMultipartFile("image", two.content()));
        when(users.actor("account")).thenReturn(student);
        when(images.decodeAll(files)).thenReturn(List.of(one, two)).thenReturn(List.of(two, one));
        when(orders.insertOrFind(1, form)).thenReturn(12L);
        Map<String,Object> prior = Map.of("beforeCount", 2, "priority", "P2", "building", form.building(),
                "room", form.room(), "category", form.category(), "description", form.description());
        when(orders.detail(student, 12)).thenReturn(Optional.of(prior));
        when(orders.image(student, 12, "before", 0)).thenReturn(Optional.of(one));
        when(orders.image(student, 12, "before", 1)).thenReturn(Optional.of(two));
        assertEquals(prior, service.create("account", form, files));
        assertEquals(CONFLICT, assertThrows(ApiException.class, () ->
                service.create("account", form, files)).status());
        verifyNoInteractions(notices);
    }
}
