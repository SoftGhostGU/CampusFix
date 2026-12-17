package campus.service;

import campus.domain.Actor;
import campus.domain.OrderStatus;
import campus.dto.OrderChange;
import campus.exception.ApiException;
import campus.repository.OrderRepository;
import campus.repository.UserRepository;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static campus.domain.OrderStatus.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock UserRepository users;
    @Mock OrderRepository orders;
    @Mock ImageService images;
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
}
