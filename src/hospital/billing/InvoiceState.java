package hospital.billing;

import java.io.Serializable;

/** Saved inside Invoice, so it must be Serializable (its subclasses inherit that). */
public abstract class InvoiceState implements Serializable {
    private static final long serialVersionUID = 1L;
}

