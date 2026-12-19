package backend.billing;

public class UnpaidState extends InvoiceState {
    private static final long serialVersionUID = 1L;

    @Override
    public InvoiceStatus getStatus() { return InvoiceStatus.UNPAID; }

    @Override
    public boolean allowsChanges() { return true; }

    @Override
    public void pay(Invoice invoice, Payment payment) { accept(invoice, payment); }
}
