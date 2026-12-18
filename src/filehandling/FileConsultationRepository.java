package filehandling;

import backend.consultation.*;
import exceptions.*;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileConsultationRepository extends FileRepository<Consultation> {
    private static final Path DEFAULT_FILE = Paths.get("data", "consultations.dat");

    public FileConsultationRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileConsultationRepository(Path file) throws PersistenceException { super(file); }

    public String generateId() { return nextId(Consultation.ID_PREFIX); }

    public List<Consultation> findByPatient(String patientId) {
        return query(c -> c.getPatientId().equals(patientId));
    }

    public List<Consultation> findByAppointment(String appointmentId) {
        return query(c -> c.getAppointmentId().equals(appointmentId));
    }

    public List<Consultation> findByStatus(ConsultationStatus status) {
        return query(c -> c.getStatus() == status);
    }
}
