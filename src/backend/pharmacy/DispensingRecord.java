package backend.pharmacy;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.ValidationException;
import java.time.LocalDateTime;

public class DispensingRecord extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "DSP";

    private final String prescriptionId;
    private final String prescriptionItemId;
    private final String medicationId;
    private final int requestedQty;
    private final int dispensedQty;
    private final DispenseStatus status;
    private final RejectionReason reason;
    private final String pharmacistId;
    private final double unitPrice;
    private final LocalDateTime dispensedAt = LocalDateTime.now();

    public DispensingRecord(String id, String prescriptionId, String prescriptionItemId,
                            String medicationId, int requestedQty, int dispensedQty,
                            DispenseStatus status, RejectionReason reason, String pharmacistId,
                            double unitPrice) {
        super(id);
        if (status == null) {
            throw new ValidationException("Dispense status is required.");
        }
        if (requestedQty <= 0 || dispensedQty < 0 || dispensedQty > requestedQty) {
            throw new ValidationException("Dispensed quantity must be between 0 and the requested quantity.");
        }
        boolean consistent = switch (status) {
            case FULL -> dispensedQty == requestedQty;
            case PARTIAL -> dispensedQty > 0 && dispensedQty < requestedQty;
            case REJECTED -> dispensedQty == 0;
        };
        if (!consistent) {
            throw new ValidationException("Dispensed quantity does not match the status " + status + ".");
        }
        if (status == DispenseStatus.REJECTED && reason == null) {
            throw new ValidationException("A rejection reason is required.");
        }
        if (Double.isNaN(unitPrice) || unitPrice < 0) {
            throw new ValidationException("Unit price cannot be negative.");
        }
        this.prescriptionId = Validations.validateId(prescriptionId);
        this.prescriptionItemId = Validations.validateId(prescriptionItemId);
        this.medicationId = Validations.validateId(medicationId);
        this.requestedQty = requestedQty;
        this.dispensedQty = dispensedQty;
        this.status = status;
        this.reason = reason;
        this.pharmacistId = Validations.validateId(pharmacistId);
        this.unitPrice = unitPrice;
    }

    public double getLineTotal() { return dispensedQty * unitPrice; }

    public String getPrescriptionId() { return prescriptionId; }
    public String getPrescriptionItemId() { return prescriptionItemId; }
    public String getMedicationId() { return medicationId; }
    public int getRequestedQty() { return requestedQty; }
    public int getDispensedQty() { return dispensedQty; }
    public DispenseStatus getStatus() { return status; }
    public RejectionReason getReason() { return reason; }
    public String getPharmacistId() { return pharmacistId; }
    public double getUnitPrice() { return unitPrice; }
    public LocalDateTime getDispensedAt() { return dispensedAt; }
}
