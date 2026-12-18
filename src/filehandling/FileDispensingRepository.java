package filehandling;
import backend.pharmacy.DispensingRecord;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileDispensingRepository extends FileRepository<DispensingRecord> {
    private static final Path DEFAULT_FILE = Paths.get("data", "dispensing.dat");

    public FileDispensingRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileDispensingRepository(Path file) throws PersistenceException { super(file); }

    public String generateId() { return nextId(DispensingRecord.ID_PREFIX); }

    public List<DispensingRecord> findByPrescription(String prescriptionId) {
        return query(r -> prescriptionId != null && prescriptionId.equals(r.getPrescriptionId()));
    }

    public List<DispensingRecord> findByMedication(String medicationId) {
        return query(r -> r.getMedicationId().equals(medicationId));
    }
}
