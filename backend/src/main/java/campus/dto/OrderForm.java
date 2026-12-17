package campus.dto;

import java.util.Objects;

public record OrderForm(String requestId, String category, String building, String room, String description) {
    public OrderForm {
        room = Objects.toString(room, "").strip();
        description = Objects.toString(description, "").strip();
    }
}
