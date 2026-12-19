package campus.service;

import campus.dto.OrderChange.Usage;
import campus.repository.InventoryRepository;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional
public class InventoryService {
    private final InventoryRepository inventory;
    public InventoryService(InventoryRepository inventory) { this.inventory = inventory; }

    public record Material(String name, String unit, BigDecimal price, int threshold, boolean enabled) {}

    @Transactional(readOnly=true)
    public Map<String,Object> overview(int page) {
        require(page > 0 && page <= 100000, BAD_REQUEST, "页码无效");
        return Map.of("items",inventory.materials(),"records",inventory.records((page-1)*20),
                "total",inventory.count());
    }

    public void save(Long id, Material item) {
        require(item.price()!=null && item.price().scale() <= 2 && item.price().signum() >= 0
                && item.price().compareTo(new BigDecimal("99999999.99")) <= 0
                && item.threshold() >= 0 && item.threshold() <= 1000000, BAD_REQUEST, "单价或预警数量无效");
        if (id == null) {
            require(item.name()!=null && !item.name().isBlank() && item.name().length() <= 40
                    && item.unit()!=null && !item.unit().isBlank() && item.unit().length() <= 8,
                    BAD_REQUEST, "请填写物资名称与单位");
            require(inventory.create(item.name().strip(),item.unit().strip(),item.price(),item.threshold()),
                    CONFLICT, "物资名称已存在");
        } else {
            require(inventory.configure(id,item.price(),item.threshold(),item.enabled()), NOT_FOUND, "物资不存在");
        }
    }

    public void receive(long id, int quantity, long actor) {
        require(quantity > 0 && quantity <= 1000000, BAD_REQUEST, "入库数量须为 1–1000000");
        require(inventory.move(id,quantity,null,actor), CONFLICT, "物资不可用或超出库存上限");
    }

    public void consume(long order, List<Usage> lines, long actor) {
        require(lines.size() <= 50, BAD_REQUEST, "每单最多 50 种物资");
        // Acquire locks in a consistent order even when two workers select items in reverse order.
        var quantities = new TreeMap<Long,Integer>();
        for (var line : lines) {
            require(line != null && line.materialId()>0 && line.quantity()>0 && line.quantity()<=1000000,
                    BAD_REQUEST, "领用数量须为 1–1000000");
            require(quantities.put(line.materialId(),line.quantity()) == null, BAD_REQUEST, "请合并重复物资");
        }
        quantities.forEach((id,qty) -> require(inventory.move(id,-qty,order,actor), CONFLICT,
                "物资 #" + id + " 库存不足或已停用，本次完工及领用已回滚"));
    }
}
