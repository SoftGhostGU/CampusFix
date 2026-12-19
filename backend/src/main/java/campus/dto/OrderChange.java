package campus.dto;

import java.util.List;

public record OrderChange(Integer version, Long assigneeId, String resultDesc, Integer rating, String content,
                          List<Usage> materials) {
    public record Usage(long materialId, int quantity) {}
    public OrderChange(Integer version, Long assigneeId, String resultDesc, Integer rating, String content) {
        this(version, assigneeId, resultDesc, rating, content, List.of());
    }
}
