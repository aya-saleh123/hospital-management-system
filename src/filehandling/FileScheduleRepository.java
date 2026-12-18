package filehandling;

import backend.appointment.WorkingSchedule;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileScheduleRepository extends FileRepository<WorkingSchedule> {
    private static final Path DEFAULT_FILE = Paths.get("data", "schedules.dat");

    public FileScheduleRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileScheduleRepository(Path file) throws PersistenceException { super(file); }

    /** Next free id: SCH-0001, SCH-0002 ... */
    public String generateId() { return nextId(WorkingSchedule.ID_PREFIX); }

    public List<WorkingSchedule> findByDoctor(String doctorId) {
        return query(s -> s.getDoctorId().equals(doctorId));
    }
}
