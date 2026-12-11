package filehandling;

import hospital.billing.Invoice;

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
}