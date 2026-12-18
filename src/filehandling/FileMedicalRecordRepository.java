package filehandling;

import backend.consultation.MedicalRecord;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

public class FileMedicalRecordRepository extends FileRepository<MedicalRecord> {
    private static final Path DEFAULT_FILE = Paths.get("data", "medical_records.dat");

    public FileMedicalRecordRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileMedicalRecordRepository(Path file) throws PersistenceException { super(file); }

    public Optional<MedicalRecord> findByPatient(String patientId) {
        return findById(MedicalRecord.idFor(patientId));
    }
}
