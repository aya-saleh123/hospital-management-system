package filehandling;

import backend.appointment.Appointment;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.util.List;

public class FileAppointmentRepository extends FileRepository<Appointment> {
    private static final Path DEFAULT_FILE = Paths.get("data", "appointments.dat");

    public FileAppointmentRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileAppointmentRepository(Path file) throws PersistenceException { super(file); }

    /** Next free id: APT-0001, APT-0002 ... */
    public String generateId() { return nextId(Appointment.ID_PREFIX); }

    public List<Appointment> findByDoctor(String doctorId) {
        return query(a -> doctorId != null && doctorId.equals(a.getDoctorId()));
    }

    public List<Appointment> findByPatient(String patientId) {
        return query(a -> a.getPatientId().equals(patientId));
    }

    /** All appointments whose date is between from and to (both included). */
    public List<Appointment> findBetween(LocalDate from, LocalDate to) {
        return query(a -> {
            LocalDate date = a.getDateTime().toLocalDate();
            return !date.isBefore(from) && !date.isAfter(to);
        });
    }
}
