package campus.ai;

import campus.domain.Actor;
import campus.exception.ApiException;
import campus.repository.DispatchRepository;
import campus.repository.UserRepository;
import campus.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.junit.jupiter.api.Test;

import static campus.ai.DispatchService.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AssistantTest {
    @Test
    void toolsCannotWriteOrChangeTheirScope() throws Exception {
        var tools = new DispatchTools();
        var args = new ObjectMapper().readTree("""
                {"period":"today","category":"水暖","priority":"P0","status":"ALL",
                 "risk":false,"building":"全部","propose":true}
                """);
        assertThrows(ApiException.class, () -> tools.invoke("assign", args));
        tools.invoke("queue", args);
        assertEquals(DispatchTools.State.PENDING, tools.selected().status());
        assertEquals(DispatchTools.Urgency.P0, tools.selected().priority());
    }

    @Test
    void equalLoadFavorsExperienceThenRebalancesAndRejectsReplay() {
        var users = mock(UserRepository.class);
        var data = mock(DispatchRepository.class);
        var orders = mock(OrderService.class);
        var service = new DispatchService(mock(CampusModel.class), data, orders, users, new DispatchPlans.Local());
        when(users.actor("a")).thenReturn(new Actor(1,true));
        when(users.actor("b")).thenReturn(new Actor(2,true));
        when(users.actor("c")).thenReturn(new Actor(3,false));
        when(orders.options()).thenReturn(Map.of("buildings",List.of("闵行·第四教学楼")));
        when(data.workers()).thenReturn(List.of(new Worker(1,"甲",1,0,null,null),new Worker(2,"乙",1,2,2.0,4.0)));
        when(data.experience()).thenReturn(Map.of("门窗",Map.of(2L,2)));
        when(data.jobs(any(),isNull())).thenReturn(List.of(
                new Job(1,"A","楼","门","门窗","P1","PENDING",null,0),
                new Job(2,"B","楼","窗","门窗","P1","PENDING",null,0)));
        assertThrows(ApiException.class, () -> service.ask("c","","suggest"));
        var plan = (Plan)service.ask("a","","suggest").get("plan");
        assertEquals(2,plan.items().get(0).worker().id());
        assertEquals(1,plan.items().get(1).worker().id());
        var input = new Confirmation(plan.token(),List.of(1L));
        assertThrows(ApiException.class, () -> service.confirm("b",input));
        assertThrows(ApiException.class, () -> service.confirm("a",new Confirmation(plan.token(),List.of(9L))));
        verify(orders,never()).change(anyString(),anyLong(),anyString(),any());
        assertEquals(1,service.confirm("a",input));
        verify(orders).change(eq("a"),eq(1L),eq("assign"),argThat(c -> c.assigneeId()==2L));
        assertThrows(ApiException.class, () -> service.confirm("a",input));
    }

    @Test
    void cleanAndRank() {
        var text = CampusModel.clean("联系人：张三，电话 13900001234，a@example.com，漏水");
        assertFalse(text.contains("张三") || text.contains("@") || text.contains("139"));
        assertTrue(text.contains("漏水"));
        assertEquals(1,CaseSearch.cosine(new double[]{2,0},new double[]{1,0}));
        assertEquals(0,CaseSearch.cosine(new double[]{0,0},new double[]{1,0}));
    }
}
