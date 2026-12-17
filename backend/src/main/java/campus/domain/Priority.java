package campus.domain;

/** Both deadlines are measured from the original submission. */
public enum Priority {
    P0(15, 120), P1(120, 480), P2(1440, 2880), P3(2880, 5760);

    public final int responseMinutes;
    public final int completionMinutes;

    Priority(int responseMinutes, int completionMinutes) {
        this.responseMinutes = responseMinutes;
        this.completionMinutes = completionMinutes;
    }
}
