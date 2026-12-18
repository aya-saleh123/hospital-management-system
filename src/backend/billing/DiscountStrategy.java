package backend.billing;

import java.io.Serializable;

/**
 * STRATEGY pattern: one class per way of giving a discount (none, fixed amount, percentage).
 * Invoice only calls discountFor(); a new kind of discount is a new class and Invoice does not change.
 * Extends Serializable so NoDiscount / FixedDiscount / PercentageDiscount can be saved inside Invoice.
 */
public interface DiscountStrategy extends Serializable {

    /** How much to take off this subtotal (never more than the subtotal). */
    double discountFor(double subtotal);

    /** Short text for the screen, e.g. "10.00% off". */
    String describe();
}
