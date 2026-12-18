package backend.billing;

import backend.consultation.ClinicalValidation;

import java.io.Serializable;

/** One line of an invoice: description, quantity and unit price (a row of the "Invoice Items" table). */
public class InvoiceItem implements Serializable {
    private static final long serialVersionUID = 1L;

    private final String description;
    private final int quantity;
    private final double unitPrice;

    public InvoiceItem(String description, int quantity, double unitPrice) {
        this.description = ClinicalValidation.requireText(description, "Description", 100);
        this.quantity = ClinicalValidation.requireInRange(quantity, "Quantity", 1, 1000);
        this.unitPrice = ClinicalValidation.requireInRange(unitPrice, "Unit price", 0, 99999.99);
    }

    /** quantity x unit price, rounded to cents. */
    public double getAmount() { return Math.round(quantity * unitPrice * 100) / 100.0; }

    public String getDescription() { return description; }
    public int getQuantity() { return quantity; }
    public double getUnitPrice() { return unitPrice; }
}
