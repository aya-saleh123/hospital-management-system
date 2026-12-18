package backend.pharmacy;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.ValidationException;
import java.time.LocalDateTime;

/**
 * One dispensing EVENT for one prescription item (immutable audit trail).
 * Rules: requestedQty = what was still owed on the item at that moment;
 *        dispensedQty = what the pharmacist actually handed over in THIS event.
 *   FULL     -> dispensed == requested   (this event finished the item)
 *   PARTIAL  -> 0 < dispensed < requested
 *   REJECTED -> dispensed == 0, and a reason is required
 * The sum of dispensedQty over an item's records equals PrescriptionItem.getDispensedQty().
 * unitPrice is copied here so a later price change never alters an old invoice.
 */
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
    private final RejectionReason reason;      // required for REJECTED, optional for PARTIAL, else null
    private final String pharmacistId;
    private final double unitPrice;            // price at the moment of dispensing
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

    /** What billing charges for this event: dispensed units x price at that time (0 if rejected). */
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
