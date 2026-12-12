package Backend.pharmacy;

import Backend.hospital.Entity;

import java.time.LocalDateTime;

public class DispensingRecord extends Entity {
    private static final long serialVersionUID = 1L;

    /** Prefix used by FileDispensingRepository.generateId() -> DSP-0001, DSP-0002 ... */
    public static final String ID_PREFIX = "DSP";

    private final String prescriptionId;       // what was asked for (from the prescription module)
    private final String prescriptionItemId;
    private final String medicationId;
    private final int requestedQty;
    private final int dispensedQty;
    private final DispenseStatus status;
    private final RejectionReason reason;      // only for REJECTED or PARTIAL, otherwise null
    private final String pharmacistId;
    private final LocalDateTime dispensedAt = LocalDateTime.now();

    public DispensingRecord(String id, String prescriptionId, String prescriptionItemId,
                            String medicationId, int requestedQty, int dispensedQty,
                            DispenseStatus status, RejectionReason reason, String pharmacistId) {
        super(id);
        if (requestedQty <= 0 || dispensedQty < 0 || dispensedQty > requestedQty) {
            throw new IllegalArgumentException("Dispensed quantity must be between 0 and the requested quantity.");
        }
        if (status == null || medicationId == null || pharmacistId == null) {
            throw new IllegalArgumentException("Status, medication and pharmacist are required.");
        }
        this.prescriptionId = prescriptionId;
        this.prescriptionItemId = prescriptionItemId;
        this.medicationId = medicationId;
        this.requestedQty = requestedQty;
        this.dispensedQty = dispensedQty;
        this.status = status;
        this.reason = reason;
        this.pharmacistId = pharmacistId;
    }

    public String getPrescriptionId() { return prescriptionId; }
    public String getPrescriptionItemId() { return prescriptionItemId; }
    public String getMedicationId() { return medicationId; }
    public int getRequestedQty() { return requestedQty; }
    public int getDispensedQty() { return dispensedQty; }
    public DispenseStatus getStatus() { return status; }
    public RejectionReason getReason() { return reason; }
    public String getPharmacistId() { return pharmacistId; }
    public LocalDateTime getDispensedAt() { return dispensedAt; }
}
