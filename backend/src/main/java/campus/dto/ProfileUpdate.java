package campus.dto;

import java.util.Objects;

public record ProfileUpdate(String name, String phone, String email) {
    public ProfileUpdate {
        name = Objects.toString(name, "").strip();
        phone = Objects.toString(phone, "").strip();
        email = Objects.toString(email, "").strip();
    }
}
