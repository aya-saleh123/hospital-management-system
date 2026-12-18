package backend.consultation;

public enum PrescriptionStatus {
    PENDING,
    PARTIALLY_DISPENSED,
    DISPENSED,
    REJECTED;

    public boolean isOpenForPharmacy() {
        return this == PENDING || this == PARTIALLY_DISPENSED;
    }

    public boolean isFinished() {
        return this == DISPENSED || this == REJECTED;
    }
}
