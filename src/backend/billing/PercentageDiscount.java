package backend.billing;
import backend.consultation.ClinicalValidation;

import java.util.Locale;

/** A percentage off the subtotal, e.g. 10 means 10%. */
public class PercentageDiscount implements DiscountStrategy {
    private static final long serialVersionUID = 1L;

    private final double percent;

    public PercentageDiscount(double percent) {
        this.percent = ClinicalValidation.requireInRange(percent, "Discount percentage", 0.01, 100);
    }

    @Override
    public double discountFor(double subtotal) {
        return Math.round(subtotal * percent) / 100.0;      // rounded to cents
    }

    @Override
    public String describe() { return String.format(Locale.ROOT, "%.2f%% off", percent); }

    public double getPercent() { return percent; }
}
