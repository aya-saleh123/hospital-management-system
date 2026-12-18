package backend.consultation;
public enum ConsultationStatus {
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    public boolean isFinished() {
        return this != IN_PROGRESS;
    }

    public boolean canMoveTo(ConsultationStatus next) {
        return this == IN_PROGRESS && next != null && next != IN_PROGRESS;
    }
}
