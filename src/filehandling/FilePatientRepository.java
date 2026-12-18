package filehandling;

import backend.hospital.Patient;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;

public class FilePatientRepository extends FileRepository<Patient>{
    private static final Path DEFAULT_FILE = Paths.get("data", "patients.dat");

    public FilePatientRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FilePatientRepository(Path file) throws PersistenceException { super(file); }

    public String generateId() { return nextId(Patient.ID_PREFIX); }
}
