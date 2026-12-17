package campus.dto;

public record OrderChange(Integer version, Long assigneeId, String resultDesc, Integer rating, String content) {}
