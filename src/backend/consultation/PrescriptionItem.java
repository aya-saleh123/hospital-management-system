package backend.consultation;
import backend.hospital.Validations;
import backend.pharmacy.DispenseStatus;
import exceptions.InvalidOperationException;
import java.io.Serializable;


public class PrescriptionItem implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String itemId;
    private final String medicationId;
    private final String dosage;
    private final String frequency;
    private final int durationDays;
    private final String instructions;
    private final int quantity;

    private int dispensedQty = 0;
    private DispenseStatus dispenseStatus = null;

    public PrescriptionItem(String itemId, String medicationId, String dosage, String frequency,
                            int durationDays, String instructions, int quantity) {
        this.itemId = Validations.validateId(itemId);
        this.medicationId = Validations.validateId(medicationId);
        this.dosage = ClinicalValidation.requireText(dosage, "Dosage", 60);
        this.frequency = ClinicalValidation.requireText(frequency, "Frequency", 60);
        this.durationDays = ClinicalValidation.requireInRange(durationDays, "Duration (days)", 1, 365);
        this.instructions = ClinicalValidation.optionalText(instructions, "Instructions", 200);
        this.quantity = ClinicalValidation.requireInRange(quantity, "Quantity", 1, 1000);
    }

    public void recordDispensing(int qty) {
        ClinicalValidation.requirePositive(qty, "Dispensed quantity");
        if (isFinished()) {
            throw new InvalidOperationException("This medication is already " + dispenseStatus + ".");
        }
        if (dispensedQty + qty > quantity) {
            throw new InvalidOperationException("Cannot dispense " + qty + ": only "
                    + getRemainingQuantity() + " left to dispense.");
        }
        dispensedQty += qty;
        dispenseStatus = (dispensedQty == quantity) ? DispenseStatus.FULL : DispenseStatus.PARTIAL;
    }

    public void reject() {
        if (dispenseStatus != null) {
            throw new InvalidOperationException("Only a pending medication can be rejected.");
        }
        dispenseStatus = DispenseStatus.REJECTED;
    }

    public boolean isPending() { return dispenseStatus == null; }

    public boolean isFinished() {
        return dispenseStatus == DispenseStatus.FULL || dispenseStatus == DispenseStatus.REJECTED;
    }

    public int getRemainingQuantity() { return quantity - dispensedQty; }

    public String getItemId() { return itemId; }
    public String getMedicationId() { return medicationId; }
    public String getDosage() { return dosage; }
    public String getFrequency() { return frequency; }
    public int getDurationDays() { return durationDays; }
    public String getInstructions() { return instructions; }
    public int getQuantity() { return quantity; }
    public int getDispensedQty() { return dispensedQty; }
    public DispenseStatus getDispenseStatus() { return dispenseStatus; }
}
