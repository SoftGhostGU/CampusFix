package campus.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpSession;
import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@Tag(name="跨页面助手")
@RestController
@RequestMapping("/api/ai/chat")
public class ChatController {
    private final AssistantChat chat;

    public ChatController(AssistantChat chat) { this.chat=chat; }

    @Operation(summary="查询或继续当前对话")
    @PostMapping
    public Map<String,Object> ask(Principal user,@RequestBody AssistantChat.Request request,HttpSession session) {
        return chat.chat(user.getName(),request,session);
    }

    @Operation(summary="流式解读当前查询结果")
    @PostMapping(value="/interpret", produces="text/event-stream")
    public reactor.core.publisher.Flux<Map<String,String>> interpret(Principal user,@RequestParam String context,
                                                                   HttpSession session) {
        return chat.interpret(user.getName(),context,session);
    }

    @Operation(summary="清除当前会话的助手上下文")
    @DeleteMapping
    public void clear(HttpSession session) { session.removeAttribute(AssistantChat.class.getName()); }
}
