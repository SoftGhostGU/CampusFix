package campus.dto;

import campus.domain.Priority;
import java.util.Objects;

public record OrderForm(String requestId, String category, String building, String room, String description,
                        Priority priority) {
    public OrderForm {
        if (priority == null) priority = Priority.P2;
        room = Objects.toString(room, "").strip();
        description = Objects.toString(description, "").strip();
    }
}
