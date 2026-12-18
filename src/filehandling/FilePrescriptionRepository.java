package filehandling;

import backend.consultation.Prescription;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Needed by the pharmacy (to list pending prescriptions) and by the consultation module
 * (to save the prescription the doctor writes). Both modules share this one repository.
 */
public class FilePrescriptionRepository extends FileRepository<Prescription> {
    private static final Path DEFAULT_FILE = Paths.get("data", "prescriptions.dat");

    public FilePrescriptionRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FilePrescriptionRepository(Path file) throws PersistenceException { super(file); }

    /** Next free id: RX-0001, RX-0002 ... */
    public String generateId() { return nextId(Prescription.ID_PREFIX); }

    public List<Prescription> findByPatient(String patientId) {
        return query(p -> p.getPatientId().equals(patientId));
    }

    public List<Prescription> findByConsultation(String consultationId) {
        return query(p -> p.getConsultationId().equals(consultationId));
    }

    /** PENDING or PARTIALLY_DISPENSED: the pharmacist still has work to do. */
    public List<Prescription> findOpenForPharmacy() {
        return query(p -> p.getStatus().isOpenForPharmacy());
    }
}
