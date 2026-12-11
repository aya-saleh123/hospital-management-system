package hospital.pharmacy;

import java.io.Serializable;

public class InventoryItem implements Serializable {
    private static final long serialVersionUID = 1L;
    String medicationId;		//link to Medication
    int quantity;	//current stock, never below 0
    int reorderLevel;
}
