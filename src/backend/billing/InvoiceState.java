package backend.billing;

import exceptions.InvalidOperationException;

import java.io.Serializable;

/**
 * STATE pattern: one class per invoice status (UnpaidState, PartiallyPaidState, PaidState).
 * Saved inside Invoice, so it must be Serializable (its subclasses inherit that).
 *
 * The base class holds the defaults (refuse); each state overrides only what it allows,
 * the same way AbstractAppointmentState works for appointments.
 */
public abstract class InvoiceState implements Serializable {
    private static final long serialVersionUID = 1L;

    public abstract InvoiceStatus getStatus();

    /** Items and discount may only be changed while nothing has been paid. */
    public boolean allowsChanges() {
        return false;
    }

    /** Default: refuse. UnpaidState and PartiallyPaidState accept payments. */
    public void pay(Invoice invoice, Payment payment) {
        throw new InvalidOperationException("A " + getStatus() + " invoice cannot receive a payment.");
    }

    /** Shared by the states that accept a payment: add it, then move to the next state. */
    protected void accept(Invoice invoice, Payment payment) {
        invoice.addPayment(payment);                         // refuses a payment bigger than the balance
        invoice.setState(invoice.getRemaining() == 0 ? new PaidState() : new PartiallyPaidState());
    }
}
