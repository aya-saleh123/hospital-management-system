package filehandling;

import hospital.pharmacy.Medication;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileMedicationRepository extends FileRepository<Medication> {
    private static final Path DEFAULT_FILE = Paths.get("data", "medications.dat");

    public FileMedicationRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileMedicationRepository(Path file) throws PersistenceException { super(file); }

    /** Next free id: MED-0001, MED-0002 ... */
    public String generateId() { return nextId(Medication.ID_PREFIX); }

    /** Case-insensitive "contains" search, used by the pharmacy search box. */
    public List<Medication> findByName(String text) {
        String needle = text == null ? "" : text.trim().toLowerCase();
        return query(m -> m.getName().toLowerCase().contains(needle));
    }
}