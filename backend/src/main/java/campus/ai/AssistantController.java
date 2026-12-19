package campus.ai;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

@Tag(name="维修与调度助手")
@RestController
@RequestMapping("/api/ai")
public class AssistantController {
    public record Question(String question, String preset) {}
    private final RepairAssistant repair;
    private final DispatchService dispatch;
    private final CampusModel model;

    public AssistantController(RepairAssistant repair, DispatchService dispatch, CampusModel model) {
        this.repair = repair;
        this.dispatch = dispatch;
        this.model = model;
    }

    @Operation(summary="检查模型配置状态")
    @GetMapping("/status")
    public Map<String,Boolean> status() {
        return Map.of("configured", model.available());
    }

    @Operation(summary="根据照片生成报修草稿")
    @PostMapping(value="/draft", consumes="multipart/form-data")
    public Object draft(Principal user, @RequestParam MultipartFile image,
                        @RequestParam(defaultValue = "") String description) {
        return repair.draft(user.getName(), image, description);
    }

    @Operation(summary="生成只读查询结果或派单建议（管理员）")
    @PostMapping("/admin/query")
    public Object query(Principal user, @RequestBody Question input) {
        return dispatch.ask(user.getName(), input.question(), input.preset());
    }

    @Operation(summary="一次性确认已选派单（管理员）")
    @PostMapping("/admin/confirm")
    @campus.controller.OperationLog(module="工单",value="确认智能派单")
    public Object confirm(Principal user, @RequestBody DispatchService.Confirmation input) {
        return Map.of("assigned", dispatch.confirm(user.getName(), input));
    }

    @Operation(summary="流式解读维修统计（管理员）")
    @PostMapping(value="/admin/brief", produces="text/event-stream")
    public Flux<Map<String,String>> brief(Principal user, @RequestParam DispatchTools.Period period) {
        return dispatch.brief(user.getName(), period);
    }

    @Operation(summary="检索案例与生成维修建议（处理人）")
    @PostMapping("/admin/orders/{id}/advice")
    public Object advice(Principal user, @PathVariable long id, @RequestBody RepairAssistant.Request input) {
        return repair.assist(user.getName(), id, input, false);
    }

    @Operation(summary="根据实际记录整理完工说明（处理人）")
    @PostMapping("/admin/orders/{id}/report")
    public Object report(Principal user, @PathVariable long id, @RequestBody RepairAssistant.Request input) {
        return repair.assist(user.getName(), id, input, true);
    }
}
