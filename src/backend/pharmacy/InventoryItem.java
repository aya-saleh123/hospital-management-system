package backend.pharmacy;
import backend.consultation.ClinicalValidation;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.InvalidOperationException;

public class InventoryItem extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "STK";
    public static final int MAX_QUANTITY = 1_000_000;

    private final String medicationId;
    private int quantity;
    private int reorderLevel;

    public static String idFor(String medicationId) {
        return ID_PREFIX + "-" + Validations.validateId(medicationId);
    }

    public InventoryItem(String medicationId, int quantity, int reorderLevel) {
        super(idFor(medicationId));
        this.medicationId = Validations.validateId(medicationId);
        this.quantity = ClinicalValidation.requireInRange(quantity, "Stock quantity", 0, MAX_QUANTITY);
        this.reorderLevel = ClinicalValidation.requireInRange(reorderLevel, "Reorder level", 0, MAX_QUANTITY);
    }


    public void add(int qty) {
        ClinicalValidation.requirePositive(qty, "Quantity to add");
        ClinicalValidation.requireInRange(quantity + qty, "Resulting stock", 0, MAX_QUANTITY);
        quantity += qty;
    }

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
