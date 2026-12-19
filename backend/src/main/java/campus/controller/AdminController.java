package campus.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import campus.repository.*;
import campus.service.InventoryService;
import campus.service.InventoryService.Material;
import java.security.Principal;
import org.springframework.web.bind.annotation.*;

@Tag(name="系统管理（管理员）")
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final InventoryService stock;
    private final SettingsRepository settings;
    private final AuditRepository audit;
    private final UserRepository users;

    public AdminController(InventoryService stock, SettingsRepository settings, AuditRepository audit, UserRepository users) {
        this.stock = stock;
        this.settings = settings;
        this.audit = audit;
        this.users = users;
    }

    @Operation(summary="库存与出入库流水")
    @GetMapping("/stock")
    public Object stock(@RequestParam(defaultValue="1") int page) { return stock.overview(page); }

    @Operation(summary="新增物资")
    @PostMapping("/materials")
    @OperationLog(module="物资",value="新增物资")
    public void add(@RequestBody Material material) { stock.save(null,material); }

    @Operation(summary="更新价格、预警值和可用状态")
    @PutMapping("/materials/{id}")
    @OperationLog(module="物资",value="调整物资")
    public void update(@PathVariable long id,@RequestBody Material material) { stock.save(id,material); }

    @Operation(summary="采购入库")
    @PostMapping("/materials/{id}/receive")
    @OperationLog(module="物资",value="采购入库")
    public void receive(Principal user,@PathVariable long id,@RequestParam int quantity) {
        stock.receive(id,quantity,users.actor(user.getName()).id());
    }

    @Operation(summary="读取系统配置")
    @GetMapping("/settings")
    public Object settings() { return settings.settings(); }

    @Operation(summary="新增楼栋或故障类型")
    @PostMapping("/settings/{kind}")
    @OperationLog(module="配置",value="新增字典项")
    public void addEntry(@PathVariable String kind,@RequestParam String label) { settings.add(kind,label); }

    @Operation(summary="调整字典或人员可用状态")
    @PutMapping("/settings/{kind}/{id}")
    @OperationLog(module="配置",value="调整可用状态")
    public void toggle(@PathVariable String kind,@PathVariable long id,@RequestParam boolean enabled) {
        settings.toggle(kind,id,enabled);
    }

    @Operation(summary="修改优先级响应与完工时限")
    @PutMapping("/rules/{priority}")
    @OperationLog(module="配置",value="修改时限")
    public void rule(@PathVariable String priority,@RequestParam int response,@RequestParam int completion) {
        settings.setRule(priority,response,completion);
    }

    @Operation(summary="检索操作审计")
    @GetMapping("/audit")
    public Object audit(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="1") int page) {
        return audit.list(q,page);
    }
}
