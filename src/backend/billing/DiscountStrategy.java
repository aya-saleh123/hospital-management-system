package backend.billing;
import java.io.Serializable;


public interface DiscountStrategy extends Serializable {

    double discountFor(double subtotal);
    String describe();
}
