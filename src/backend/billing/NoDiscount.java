package backend.billing;

public class NoDiscount implements DiscountStrategy {
    private static final long serialVersionUID = 1L;

    @Override
    public double discountFor(double subtotal) { return 0; }

    @Override
    public String describe() { return "No discount"; }
}
