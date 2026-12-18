
package backend.hospital;
import java.io.Serializable;
import java.time.LocalDateTime;

import static backend.hospital.Validations.*;

/** Parent of EVERY class that is saved to a file (Patient, Invoice, Appointment...). */
public abstract class Entity implements Serializable {
    private static final long serialVersionUID = 1L;   // keep fixed, never change

    private final String id;
    private final LocalDateTime createdAt = LocalDateTime.now();

    protected Entity(String id) {
        this.id = validateId(id);
    }

    public String getId() { return id; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}