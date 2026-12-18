package filehandling;

import backend.queue.QueueEntry;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileQueueRepository extends FileRepository<QueueEntry> {

    private static final Path DEFAULT_FILE =
            Paths.get("data", "queue.dat");

    public FileQueueRepository() throws PersistenceException {
        this(DEFAULT_FILE);
    }

    public FileQueueRepository(Path file) throws PersistenceException {
        super(file);
    }

    public String generateId() {
        return nextId(QueueEntry.ID_PREFIX);
    }

    public List<QueueEntry> findByDoctor(String doctorId) {
        return query(q -> q.getDoctorId().equals(doctorId));
    }

    public List<QueueEntry> findByAppointment(String appointmentId) {
        return query(q -> q.getAppointmentId().equals(appointmentId));
    }
}