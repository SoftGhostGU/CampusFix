package campus.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import campus.domain.OrderImage;
import org.springdoc.core.annotations.ParameterObject;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import campus.dto.*;
import campus.service.OrderQueryService;
import campus.service.OrderService;
import campus.service.ReportUploads;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name="维修工单与统计")
@RestController
@RequestMapping("/api")
public class OrderController {
    private final OrderQueryService queries;
    private final OrderService orders;

    private final ReportUploads uploads;

    public OrderController(OrderQueryService queries, OrderService orders, ReportUploads uploads) {
        this.uploads = uploads;
        this.queries = queries;
        this.orders = orders;
    }

    @Operation(summary="报修选项与字典")
    @GetMapping("/options")
    public Map<String, Object> options() {
        return orders.formOptions();
    }

    @Operation(summary="工单列表与各状态数量",description="普通账号仅查询本人。page 从 1 开始，size 范围为 1–50。statusCounts 保留状态筛选前的分组数。")
    @GetMapping("/repair_orders")
    public Map<String, Object> list(Principal user, @ParameterObject @ModelAttribute OrderFilter filter,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "10") int size) {
        return queries.list(user.getName(), filter, page, size);
    }

    @Operation(summary="维修统计、成本与时限表现（管理员）")
    @GetMapping("/stats/repairs")
    public Map<String, Object> statistics(Principal user, @ParameterObject @ModelAttribute OrderFilter filter) {
        return queries.statistics(user.getName(), filter);
    }

    @Operation(summary="查看权限范围内的工单详情")
    @GetMapping("/repair_orders/{id}")
    public Map<String, Object> detail(Principal user, @PathVariable long id) {
        return queries.detail(user.getName(), id);
    }

    @Operation(summary="读取报修或完工照片")
    @GetMapping("/repair_orders/{id}/image")
    public ResponseEntity<byte[]> image(Principal user, @PathVariable long id,
                                        @RequestParam(defaultValue = "before") String stage,
                                        @RequestParam(defaultValue = "0") int index) {
        OrderImage image = queries.image(user.getName(), id, stage, index);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mime())).body(image.content());
    }

    @Operation(summary="暂存一张报修照片",description="校验 JPG 或 PNG，返回当前用户可用的照片标识，有效期 30 分钟。")
    @PostMapping(value="/repair_orders/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String,String> photo(Principal user, @RequestParam MultipartFile image) {
        return Map.of("token",uploads.stage(user.getName(),image));
    }

    @Operation(summary="提交图文报修",description="按 requestId 去重。按顺序提交 photoToken 或直接提交 image，1–5 张 JPG 或 PNG，每张最多 5 MiB。")
    @PostMapping(value="/repair_orders", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @OperationLog(module="工单", value="提交报修")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(Principal user, @ModelAttribute OrderForm form,
                                       @RequestParam(required=false) List<MultipartFile> image,
                                       @RequestParam(required=false) List<String> photoToken) {
        return orders.create(user.getName(), form, image, photoToken);
    }

    @Operation(summary="检查本人的同类未结工单")
    @GetMapping("/repair_orders/duplicates")
    public Map<String, Object> duplicates(Principal user, @RequestParam String building,
                                           @RequestParam String room, @RequestParam String category) {
        return queries.duplicates(user.getName(), building, room, category);
    }

    @Operation(summary="附照片完工并登记领料")
    @PostMapping(value = "/repair_orders/{id}/complete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @OperationLog(module="工单",value="完工")
    public Map<String, Object> complete(Principal user, @PathVariable long id,
                                       @RequestParam int version, @RequestParam String resultDesc,
                                       @RequestParam List<MultipartFile> image,
                                       @RequestPart(required=false) List<OrderChange.Usage> materials) {
        return orders.change(user.getName(), id, "complete",
                new OrderChange(version, null, resultDesc, null, null, materials), image);
    }

    @Operation(summary="补充故障说明与照片")
    @PostMapping(value = "/repair_orders/{id}/resubmit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @OperationLog(module="工单",value="补充提交")
    public Object resubmit(Principal user,@PathVariable long id,@RequestParam int version,
                           @RequestParam String content,@RequestParam List<MultipartFile> image) {
        return orders.change(user.getName(),id,"resubmit",new OrderChange(version,null,null,null,content),image);
    }

    @Operation(summary="变更工单状态或提交评价",description="状态变更携带当前 version。派单提供 assigneeId，完工提供 resultDesc 和可选 materials，评价提供 rating（1–5）。版本冲突返回 409，请重新读取工单。")
    @PostMapping(value = "/repair_orders/{id}/{action}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @OperationLog(module="工单", value="工单操作")
    public Map<String, Object> change(Principal user, @PathVariable long id, @Parameter(schema=@Schema(allowableValues={"assign","reassign","accept","complete","return",
                                              "resubmit","rework","cancel","review"})) @PathVariable String action,
                                      @RequestBody OrderChange change) {
        return orders.change(user.getName(), id, action, change);
    }
}
