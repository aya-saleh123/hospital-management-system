package backend.billing;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.InvalidOperationException;
import exceptions.ValidationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Invoice extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "INV";

    private final String patientId;
    private final String consultationId;
    private final List<InvoiceItem> items = new ArrayList<>();
    private final List<Payment> payments = new ArrayList<>();
    private DiscountStrategy discount = new NoDiscount();
    private InvoiceState state = new UnpaidState();

    public Invoice(String id, String patientId, String consultationId) {
        super(id);
        this.patientId = Validations.validateId(patientId);
        this.consultationId = Validations.validateId(consultationId);
    }


    public void addItem(InvoiceItem item) {
        requireChangeable();
        if (item == null) {
            throw new ValidationException("Invoice item is required.");
        }
        items.add(item);
    }

    public void setDiscount(DiscountStrategy newDiscount) {
        requireChangeable();
        if (newDiscount == null) {
            throw new ValidationException("Discount is required.");
        }
        double subtotal = getSubtotal();
        if (subtotal > 0 && round(subtotal - newDiscount.discountFor(subtotal)) <= 0) {
            throw new ValidationException("The discount cannot cover the whole invoice.");
        }
        this.discount = newDiscount;
    }

    public void pay(Payment payment) {
        if (payment == null) {
            throw new ValidationException("Payment is required.");
        }
        state.pay(this, payment);
    }

    public double getSubtotal() {
        return round(items.stream().mapToDouble(InvoiceItem::getAmount).sum());
    }

    public double getDiscountAmount() {
        double subtotal = getSubtotal();
        return round(discount.discountFor(subtotal));
    }

    public double getTotal() { return round(getSubtotal() - getDiscountAmount()); }

    public double getPaidAmount() {
        return round(payments.stream().mapToDouble(Payment::getAmount).sum());
    }

    public double getRemaining() { return round(getTotal() - getPaidAmount()); }

    public InvoiceStatus getStatus() { return state.getStatus(); }


    public String getPatientId() { return patientId; }
    public String getConsultationId() { return consultationId; }
    public DiscountStrategy getDiscount() { return discount; }
    public InvoiceState getState() { return state; }
    public List<InvoiceItem> getItems() { return Collections.unmodifiableList(items); }
    public List<Payment> getPayments() { return Collections.unmodifiableList(payments); }



    void addPayment(Payment payment) {
        if (payment.getAmount() > getRemaining()) {
            throw new ValidationException("The payment (" + payment.getAmount()
                    + ") is more than the remaining balance (" + getRemaining() + ").");
        }
        payments.add(payment);
    }

    void setState(InvoiceState state) { this.state = state; }



    private void requireChangeable() {
        if (!state.allowsChanges()) {
            throw new InvalidOperationException("Items and discount can only be changed before any payment.");
        }
    }

    private static double round(double value) { return Math.round(value * 100) / 100.0; }
}
