package backend.billing;

import exceptions.InvalidOperationException;

/** The balance is settled. Final state: nothing can be paid or changed any more. */
public class PaidState extends InvoiceState {
    private static final long serialVersionUID = 1L;

    @Override
    public InvoiceStatus getStatus() { return InvoiceStatus.PAID; }

    @Override
    public void pay(Invoice invoice, Payment payment) {
        throw new InvalidOperationException("This invoice is already fully paid.");
    }
}
