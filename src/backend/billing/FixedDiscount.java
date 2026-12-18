package backend.billing;
import backend.consultation.ClinicalValidation;

import java.util.Locale;

/** A fixed amount off, e.g. EGP 50. */
public class FixedDiscount implements DiscountStrategy {
    private static final long serialVersionUID = 1L;

    private final double amount;

    public FixedDiscount(double amount) {
        this.amount = ClinicalValidation.requireInRange(amount, "Discount amount", 0.01, 99999.99);
    }

    @Override
    public double discountFor(double subtotal) { return Math.min(amount, subtotal); }

    @Override
    public String describe() { return String.format(Locale.ROOT, "EGP %.2f off", amount); }

    public double getAmount() { return amount; }
}
