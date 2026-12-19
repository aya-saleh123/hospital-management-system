package backend.billing;

public class PartiallyPaidState extends InvoiceState {
    private static final long serialVersionUID = 1L;

    @Override
    public InvoiceStatus getStatus() { return InvoiceStatus.PARTIALLY_PAID; }

    @Override
    public void pay(Invoice invoice, Payment payment) { accept(invoice, payment); }
}
