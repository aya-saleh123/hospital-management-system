package hospital.billing;

import java.io.Serializable;

/** Extends Serializable so NoDiscount / FixedDiscount / PercentageDiscount can be saved inside Invoice. */
public interface DiscountStrategy extends Serializable {

}
