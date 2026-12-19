package campus.ai;

import campus.domain.Actor;
import campus.exception.ApiException;
import campus.repository.AssistantRepository;
import campus.repository.UserRepository;
import campus.service.OrderService;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

import static campus.ai.AssistantChat.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.http.HttpStatus.*;

class ConversationTest {
    final CampusModel model = mock(CampusModel.class);
    final AssistantRepository data = mock(AssistantRepository.class);
    final OrderService orders = mock(OrderService.class);
    final UserRepository users = mock(UserRepository.class);
    final MockHttpSession session = new MockHttpSession();
    final AssistantChat chat = new AssistantChat(model, users, mock(DispatchService.class),
            data, orders, new StudentAssistant(data, orders, model));

    @BeforeEach
    void setup() {
        when(users.actor("student")).thenReturn(new Actor(1,false));
        when(users.actor("admin")).thenReturn(new Actor(3,true));
        when(users.actor("other")).thenReturn(new Actor(4,true));
        when(orders.options()).thenReturn(Map.of("activeCategories",List.of("水暖"),
                "activeBuildings",List.of("闵行·第四教学楼"),"categories",List.of("水暖"),"buildings",List.of("闵行·第四教学楼")));
    }

    @Test
    void combineOnlyMatchingEquipmentRequests() {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var history = json.createObjectNode().put("topic","ASSET").put("keyword","WT-005");
        var parts = json.createObjectNode().put("topic","PARTS").put("keyword","WT-005");
        var tools = new DispatchTools();
        tools.inspectDevicePair(history,parts);
        assertEquals("WT-005",tools.keyword());
        assertEquals("PARTS",tools.selected().tool());
        assertThrows(ApiException.class,()->tools.inspectDevicePair(parts,history.put("keyword","WT-006")));
        assertThrows(ApiException.class,()->tools.inspectDevicePair(parts,parts));
    }

    @Test
    void expireContextAndRejectCrossAccountOrReplayedSummary() {
        var answer = chat.chat("admin",new Request("","weekly",null,null,null),session);
        String id = answer.get("context").toString();
        assertEquals(FORBIDDEN,assertThrows(ApiException.class,()->chat.interpret("student",id,session)).status());
        assertEquals(CONFLICT,assertThrows(ApiException.class,()->chat.interpret("other",id,session)).status());
        session.setAttribute(AssistantChat.class.getName(),
                new Turn(3,id,Instant.now().minusSeconds(1),null,"",null,null,List.of(),"expired"));
        assertEquals(CONFLICT,assertThrows(ApiException.class,()->chat.interpret("admin",id,session)).status());
        assertEquals(CONFLICT,assertThrows(ApiException.class,()->chat.chat("admin",
                new Request("那水暖呢","",id,null,null),session)).status());
        verifyNoInteractions(model);
    }

    @Test
    void deviceSummaryOmitsRoomAndOrderText() {
        when(data.equipment("WT-005")).thenReturn(List.of(Map.of("id",7,"code","WT-005",
                "category","水暖","room","私人房间","finished",2,"openCount",0,"cost",30)));
        when(data.recent(7)).thenReturn(List.of(Map.of("description","用户原文")));
        var answer = chat.chat("admin",new Request("","asset",null,"WT-005",null),session);
        chat.interpret("admin",answer.get("context").toString(),session);
        verify(model).summary(argThat(facts -> facts.contains("累计完工 2") && !facts.contains("私人房间")
                && !facts.contains("用户原文")));
    }

    @Test
    void unavailableProviderKeepsFaultAndAllowsLocationInNextTurn() {
        when(model.available()).thenReturn(true);
        when(model.generate(anyString(),anyString(),isNull(),eq(false)))
                .thenThrow(new ApiException(BAD_GATEWAY,"offline"));
        var answer = chat.chat("student",new Request("洗手池接口漏水","",null,null,null),session);
        var second = chat.chat("student",new Request("闵行·第四教学楼 308","",answer.get("context").toString(),null,null),session);
        assertEquals(new Draft("闵行·第四教学楼","308","水暖","洗手池接口漏水"),second.get("draft"));
        verify(model,times(1)).generate(anyString(),eq("洗手池接口漏水"),isNull(),eq(false));
        verifyNoInteractions(data);
    }

    @Test
    void ecnuStudentCanReportSharedSpacesAndShortBuildingNames() {
        when(orders.options()).thenReturn(Map.of("activeCategories",List.of("水暖","门禁","电气","多媒体"),
                "activeBuildings",List.of("闵行·剑川路6号楼","普陀·中北18舍","闵行·第四教学楼")));
        var a=chat.chat("student",new Request("报修闵行校区剑川路6号楼3层东盥洗室水龙头持续漏水","",null,null,null),session);
        assertEquals(new Draft("闵行·剑川路6号楼","3层东盥洗室","水暖","水龙头持续漏水"),a.get("draft"));
        var b=chat.chat("student",new Request("普陀校区中北18舍305室台灯不亮","",null,null,null),session);
        assertEquals(new Draft("普陀·中北18舍","305","电气","台灯不亮"),b.get("draft"));
        var c=chat.chat("student",new Request("报修四教211投影无信号","",null,null,null),session);
        assertEquals(new Draft("闵行·第四教学楼","211","多媒体","投影无信号"),c.get("draft"));
    }

    @Test
    void pendingFeedbackQuestionUsesOwnerAndReviewFilter() {
        chat.chat("student",new Request("还有哪些工单没评价？","",null,null,null),session);
        verify(data).personal(1,"review",null,null);
        verifyNoInteractions(model);
    }

    @Test
    void ordinalResolvesToPreviousVisibleOrderAndKeepsOwner() {
        when(data.personal(1,"mine",null,null)).thenReturn(List.of(Map.of("id",6),Map.of("id",23)));
        var answer = chat.chat("student",new Request("","mine",null,null,null),session);
        chat.chat("student",new Request("第二张进度","",answer.get("context").toString(),null,null),session);
        verify(data).personal(1,"",23L,null);
        verifyNoInteractions(model);
    }
}
