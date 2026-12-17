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
    public ResponseEntity<byte[]> image(Principal user, @PathVariable long id) {
        OrderImage image = queries.image(user.getName(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mime())).body(image.content());
    }

    @PostMapping("/repair_orders")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(Principal user, @ModelAttribute OrderForm form,
                                       @RequestParam MultipartFile image) {
        return orders.create(user.getName(), form, image);
    }

    @PostMapping("/repair_orders/{id}/{action}")
    public Map<String, Object> change(Principal user, @PathVariable long id, @PathVariable String action,
                                      @RequestBody OrderChange change) {
        return orders.change(user.getName(), id, action, change);
    }
}
