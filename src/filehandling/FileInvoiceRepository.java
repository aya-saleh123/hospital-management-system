package filehandling;
import backend.billing.Invoice;
import backend.billing.InvoiceStatus;
import exceptions.PersistenceException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileInvoiceRepository extends FileRepository<Invoice> {
    private static final Path DEFAULT_FILE = Paths.get("data", "invoices.dat");

    public FileInvoiceRepository() throws PersistenceException { this(DEFAULT_FILE); }

    /** Lets tests use a temporary file instead of the real one. */
    public FileInvoiceRepository(Path file) throws PersistenceException { super(file); }

    /** Next free id: INV-0001, INV-0002 ... */
    public String generateId() { return nextId(Invoice.ID_PREFIX); }

    public List<Invoice> findByPatient(String patientId) {
        return query(i -> i.getPatientId().equals(patientId));
    }

    public List<Invoice> findByConsultation(String consultationId) {
        return query(i -> i.getConsultationId().equals(consultationId));
    }

    /** UNPAID or PARTIALLY_PAID: money is still owed. */
    public List<Invoice> findUnpaid() {
        return query(i -> i.getStatus() != InvoiceStatus.PAID);
    }
}
