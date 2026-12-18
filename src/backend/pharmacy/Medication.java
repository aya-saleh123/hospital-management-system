package backend.pharmacy;

import backend.hospital.Entity;
import exceptions.ValidationException;

public class Medication extends Entity {
    private static final long serialVersionUID = 1L;

    /** Prefix used by FileMedicationRepository.generateId() -> MED-0001, MED-0002 ... */
    public static final String ID_PREFIX = "MED";

    private String name;
    private String category;
    private double unitPrice;
    private boolean active = true;

    public Medication(String id, String name, String category, double unitPrice) {
        super(id);
        this.name = validateText(name, "Medication name");
        this.category = validateText(category, "Category");
        this.unitPrice = validatePrice(unitPrice);
    }

    public String getName() { return name; }
    public String getCategory() { return category; }
    public double getUnitPrice() { return unitPrice; }
    public boolean isActive() { return active; }

    /** Edit everything at once: all three values are checked first, then assigned. */
    public void update(String name, String category, double unitPrice) {
        String cleanName = validateText(name, "Medication name");
        String cleanCategory = validateText(category, "Category");
        double cleanPrice = validatePrice(unitPrice);
        this.name = cleanName;
        this.category = cleanCategory;
        this.unitPrice = cleanPrice;
    }

    public void setName(String name) { this.name = validateText(name, "Medication name"); }
    public void setCategory(String category) { this.category = validateText(category, "Category"); }
    public void setUnitPrice(double unitPrice) { this.unitPrice = validatePrice(unitPrice); }
    public void deactivate() { this.active = false; }
    public void activate() { this.active = true; }

    private static String validateText(String text, String label) {
        String clean = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (clean.isEmpty() || clean.length() > 60) {
            throw new ValidationException(label + " must be 1 to 60 characters.");
        }
        return clean;
    }

    private static double validatePrice(double price) {
        if (Double.isNaN(price) || price < 0) {
            throw new ValidationException("Unit price cannot be negative.");
        }
        return price;
    }
}

