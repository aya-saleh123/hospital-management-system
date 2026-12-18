package backend.consultation;

public enum TestStatus {
    REQUESTED,
    RESULT_READY,
    CANCELLED;

    public boolean isFinished() {
        return this != REQUESTED;
    }

    public boolean canMoveTo(TestStatus next) {
        return this == REQUESTED && next != null && next != REQUESTED;
    }
}
