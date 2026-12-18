package backend.pharmacy;
import backend.consultation.ClinicalValidation;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.InvalidOperationException;

/**
 * Stock of ONE medication. Kept apart from Medication on purpose: Medication = "what it is and
 * what it costs" (catalog), InventoryItem = "how many we have" (changes all day).
 * Extends Entity so it can be stored by a FileRepository, like MedicalRecord (MR-<patientId>)
 * its id is derived from the medication: STK-MED-0001.
 */
public class InventoryItem extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "STK";
    public static final int MAX_QUANTITY = 1_000_000;

    private final String medicationId;
    private int quantity;       // current stock, never below 0
    private int reorderLevel;   // at or below this -> LOW_STOCK

    public static String idFor(String medicationId) {
        return ID_PREFIX + "-" + Validations.validateId(medicationId);
    }

    public InventoryItem(String medicationId, int quantity, int reorderLevel) {
        super(idFor(medicationId));
        this.medicationId = Validations.validateId(medicationId);
        this.quantity = ClinicalValidation.requireInRange(quantity, "Stock quantity", 0, MAX_QUANTITY);
        this.reorderLevel = ClinicalValidation.requireInRange(reorderLevel, "Reorder level", 0, MAX_QUANTITY);
    }

    /** Receive new stock. */
    public void add(int qty) {
        ClinicalValidation.requirePositive(qty, "Quantity to add");
        ClinicalValidation.requireInRange(quantity + qty, "Resulting stock", 0, MAX_QUANTITY);
        quantity += qty;
    }

    /** Take stock out. The last line of defence: stock can never go negative. */
    public void remove(int qty) {
        ClinicalValidation.requirePositive(qty, "Quantity to remove");
        if (qty > quantity) {
            throw new InvalidOperationException("Cannot remove " + qty + ": only " + quantity + " in stock.");
        }
        quantity -= qty;
    }

    public void setReorderLevel(int level) {
        this.reorderLevel = ClinicalValidation.requireInRange(level, "Reorder level", 0, MAX_QUANTITY);
    }

    public boolean canSupply(int qty) { return qty > 0 && qty <= quantity; }

    public StockStatus getStatus() {
        if (quantity == 0) return StockStatus.OUT_OF_STOCK;
        if (quantity <= reorderLevel) return StockStatus.LOW_STOCK;
        return StockStatus.IN_STOCK;
    }

    public String getMedicationId() { return medicationId; }
    public int getQuantity() { return quantity; }
    public int getReorderLevel() { return reorderLevel; }
}
