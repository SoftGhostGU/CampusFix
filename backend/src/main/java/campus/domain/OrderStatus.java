package campus.domain;

public enum OrderStatus {
    PENDING, RETURNED, ASSIGNED, IN_PROGRESS, COMPLETED, CANCELED;

    public boolean canMoveTo(OrderStatus next) {
        return switch (this) {
            case PENDING -> next == ASSIGNED || next == RETURNED || next == CANCELED;
            case RETURNED -> next == PENDING || next == CANCELED;
            case ASSIGNED -> next == ASSIGNED || next == IN_PROGRESS;
            case IN_PROGRESS -> next == COMPLETED;
            case COMPLETED, CANCELED -> false;
        };
    }
}
