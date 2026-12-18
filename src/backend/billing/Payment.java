package backend.billing;

import backend.consultation.ClinicalValidation;
import backend.hospital.Validations;
import exceptions.ValidationException;

import java.io.Serializable;
import java.time.LocalDateTime;

/** One payment received on an invoice (a line of the "Payment History"). */
public class Payment implements Serializable {
    private static final long serialVersionUID = 1L;

    private final double amount;
    private final PaymentMethod method;
    private final String receivedBy;                       // id of the accountant who recorded it
    private final LocalDateTime paidAt = LocalDateTime.now();

    public Payment(double amount, PaymentMethod method, String receivedBy) {
        if (method == null) {
            throw new ValidationException("Payment method is required.");
        }
        double checked = ClinicalValidation.requireInRange(amount, "Payment amount", 0.01, 9_999_999.99);
        this.amount = Math.round(checked * 100) / 100.0;   // cents only
        this.method = method;
        this.receivedBy = Validations.validateId(receivedBy);
    }

    public double getAmount() { return amount; }
    public PaymentMethod getMethod() { return method; }
    public String getReceivedBy() { return receivedBy; }
    public LocalDateTime getPaidAt() { return paidAt; }
}
