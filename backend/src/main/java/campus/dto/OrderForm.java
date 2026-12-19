package campus.dto;

import campus.domain.Priority;
import java.util.Objects;

public record OrderForm(String requestId, String category, String building, String room, String description,
                        Priority priority, String assetCode) {
    public OrderForm {
        if (priority == null) priority = Priority.P2;
        assetCode = assetCode == null || assetCode.isBlank() ? null : assetCode.strip().toUpperCase(java.util.Locale.ROOT);
        room = Objects.toString(room, "").strip();
        description = Objects.toString(description, "").strip();
    }
}
