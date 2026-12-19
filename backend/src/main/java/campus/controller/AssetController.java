package campus.controller;

import campus.dto.AssetForm;
import campus.repository.AssetRepository;
import campus.service.AssetService;
import java.util.List;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@Tag(name="设备档案")
@RestController
@RequestMapping("/api")
public class AssetController {
    private final AssetService service;
    private final AssetRepository assets;

    public AssetController(AssetService service,AssetRepository assets) {
        this.service = service;
        this.assets = assets;
    }

    @Operation(summary="按设备编号获取报修预填信息")
    @GetMapping("/assets/{code}")
    public AssetRepository.Label lookup(@PathVariable String code) { return service.lookup(code,false); }

    @Operation(summary="设备清单、工单计数与材料成本")
    @GetMapping("/admin/assets")
    public List<Map<String,Object>> list() { return assets.list(); }

    @Operation(summary="按提交时间倒序查看关联工单")
    @GetMapping("/admin/assets/{id}/history")
    public List<Map<String,Object>> history(@PathVariable long id) { return assets.history(id); }

    @Operation(summary="登记唯一设备编号")
    @PostMapping("/admin/assets")
    @OperationLog(module="设备",value="登记设备")
    public Map<String,Long> create(@RequestBody AssetForm form) { return Map.of("id",service.save(null,form)); }

    @Operation(summary="更新设备信息和可用状态，报废后无法恢复")
    @PutMapping("/admin/assets/{id}")
    @OperationLog(module="设备",value="修改设备")
    public void edit(@PathVariable long id,@RequestBody AssetForm form) { service.save(id,form); }
}
