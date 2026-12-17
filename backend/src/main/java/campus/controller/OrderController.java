package campus.controller;

import campus.domain.OrderImage;
import campus.dto.*;
import campus.service.OrderQueryService;
import campus.service.OrderService;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class OrderController {
    private final OrderQueryService queries;
    private final OrderService orders;

    public OrderController(OrderQueryService queries, OrderService orders) {
        this.queries = queries;
        this.orders = orders;
    }

    @GetMapping("/options")
    public Map<String, List<String>> options() {
        return orders.options();
    }

    @GetMapping("/repair_orders")
    public Map<String, Object> list(Principal user, @ModelAttribute OrderFilter filter,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "10") int size) {
        return queries.list(user.getName(), filter, page, size);
    }

    @GetMapping("/stats/repairs")
    public Map<String, Object> statistics(Principal user, @ModelAttribute OrderFilter filter) {
        return queries.statistics(user.getName(), filter);
    }

    @GetMapping("/repair_orders/{id}")
    public Map<String, Object> detail(Principal user, @PathVariable long id) {
        return queries.detail(user.getName(), id);
    }

    @GetMapping("/repair_orders/{id}/image")
    public ResponseEntity<byte[]> image(Principal user, @PathVariable long id,
                                        @RequestParam(defaultValue = "before") String stage,
                                        @RequestParam(defaultValue = "0") int index) {
        OrderImage image = queries.image(user.getName(), id, stage, index);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mime())).body(image.content());
    }

    @PostMapping("/repair_orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(Principal user, @ModelAttribute OrderForm form,
                                       @RequestParam List<MultipartFile> image) {
        return orders.create(user.getName(), form, image);
    }

    @GetMapping("/repair_orders/duplicates")
    public Map<String, Object> duplicates(Principal user, @RequestParam String building,
                                           @RequestParam String room, @RequestParam String category) {
        return queries.duplicates(user.getName(), building, room, category);
    }

    @PostMapping(value = "/repair_orders/{id}/complete", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> complete(Principal user, @PathVariable long id,
                                       @RequestParam int version, @RequestParam String resultDesc,
                                       @RequestParam List<MultipartFile> image) {
        return orders.change(user.getName(), id, "complete",
                new OrderChange(version, null, resultDesc, null, null), image);
    }

    @PostMapping(value = "/repair_orders/{id}/{action}", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> change(Principal user, @PathVariable long id, @PathVariable String action,
                                      @RequestBody OrderChange change) {
        return orders.change(user.getName(), id, action, change);
    }
}
