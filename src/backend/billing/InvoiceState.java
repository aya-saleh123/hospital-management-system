package backend.billing;
import exceptions.InvalidOperationException;
import java.io.Serializable;


public abstract class InvoiceState implements Serializable {
    private static final long serialVersionUID = 1L;

    public abstract InvoiceStatus getStatus();

    public boolean allowsChanges() {
        return false;
    }

    public void pay(Invoice invoice, Payment payment) {
        throw new InvalidOperationException("A " + getStatus() + " invoice cannot receive a payment.");
    }


    protected void accept(Invoice invoice, Payment payment) {
        invoice.addPayment(payment);                         // refuses a payment bigger than the balance
        invoice.setState(invoice.getRemaining() == 0 ? new PaidState() : new PartiallyPaidState());
    }
}
