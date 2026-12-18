package backend.pharmacy;

public enum RejectionReason {
    SHORTAGE,                 // not enough / no stock
    RESTRICTED_DISPENSING,    // pharmacist decision (controlled / restricted drug)
    MEDICATION_INACTIVE       // medication was withdrawn from the catalog
}
