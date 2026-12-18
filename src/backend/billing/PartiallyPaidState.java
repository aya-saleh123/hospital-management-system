package backend.billing;

/** Some amount paid, a balance remains. */
public class PartiallyPaidState extends InvoiceState {
    private static final long serialVersionUID = 1L;

    @Override
    public InvoiceStatus getStatus() { return InvoiceStatus.PARTIALLY_PAID; }

    @Override
    public void pay(Invoice invoice, Payment payment) { accept(invoice, payment); }
}
