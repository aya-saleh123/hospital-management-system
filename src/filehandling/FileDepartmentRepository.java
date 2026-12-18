package filehandling;

import backend.hospital.Department;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;

public class FileDepartmentRepository extends FileRepository<Department>{
    private static final Path DEFAULT_FILE = Paths.get("data", "departments.dat");

    public FileDepartmentRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileDepartmentRepository(Path file) throws PersistenceException { super(file); }

    public String generateId() { return nextId(Department.ID_PREFIX); }
}
