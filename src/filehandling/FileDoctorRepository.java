package filehandling;

import backend.hospital.Doctor;
import exceptions.PersistenceException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

public class FileDoctorRepository extends FileRepository<Doctor> {
    private static final Path DEFAULT_FILE = Paths.get("data", "doctors.dat");

    public FileDoctorRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileDoctorRepository(Path file) throws PersistenceException { super(file); }


    public String generateId() { return nextId(Doctor.ID_PREFIX); }


    public List<Doctor> findByDepartment(String departmentId) {
        return query(d -> d.getDepartmentId().equals(departmentId));
    }
}
