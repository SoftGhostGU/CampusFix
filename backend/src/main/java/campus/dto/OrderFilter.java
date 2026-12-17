package campus.dto;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

public record OrderFilter(String q, String category, String building, String status, String sort,
                          Boolean assignedToMe, String attention,
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    public boolean reversedDates() {
        return from != null && to != null && from.isAfter(to);
    }
}
