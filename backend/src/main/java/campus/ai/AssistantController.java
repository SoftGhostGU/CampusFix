package campus.ai;

import java.security.Principal;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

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

    @GetMapping("/status")
    public Map<String,Boolean> status() {
        return Map.of("configured", model.available());
    }

    @PostMapping("/draft")
    public Object draft(Principal user, @RequestParam MultipartFile image,
                        @RequestParam(defaultValue = "") String description) {
        return repair.draft(user.getName(), image, description);
    }

    @PostMapping("/admin/query")
    public Object query(Principal user, @RequestBody Question input) {
        return dispatch.ask(user.getName(), input.question(), input.preset());
    }

    @PostMapping("/admin/confirm")
    public Object confirm(Principal user, @RequestBody DispatchService.Confirmation input) {
        return Map.of("assigned", dispatch.confirm(user.getName(), input));
    }

    @PostMapping(value="/admin/brief", produces="text/event-stream")
    public Flux<Map<String,String>> brief(Principal user, @RequestParam DispatchTools.Period period) {
        return dispatch.brief(user.getName(), period);
    }

    @PostMapping("/admin/orders/{id}/advice")
    public Object advice(Principal user, @PathVariable long id, @RequestBody RepairAssistant.Request input) {
        return repair.assist(user.getName(), id, input, false);
    }

    @PostMapping("/admin/orders/{id}/report")
    public Object report(Principal user, @PathVariable long id, @RequestBody RepairAssistant.Request input) {
        return repair.assist(user.getName(), id, input, true);
    }
}
