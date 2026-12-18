package backend.services;

import backend.hospital.Department;
import backend.hospital.Role;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileDepartmentRepository;

import java.util.List;

public class DepartmentService {
    private final FileDepartmentRepository repo;
    private final Access access;
    private final ChangeNotifier notifier;

    public DepartmentService(FileDepartmentRepository repo, Access access , ChangeNotifier notifier) {
        this.repo = repo;
        this.access = access;
        this.notifier = notifier;
    }

    public synchronized Department add(String name) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        return addDepartment(name);
    }

    public synchronized void rename(String id, String newName) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        Department copy = EntityCopier.copyOf(get(id));
        copy.setName(newName);
        checkNotDuplicate(copy);
        save(copy);
    }

    // Called once when the program starts, so nobody needs to be logged in
    public synchronized void addSampleDepartmentsIfEmpty() throws PersistenceException {
        if (!repo.findAll().isEmpty()) {
            return;
        }
        for (String name : List.of("Cardiology", "Pediatrics", "Dermatology", "Neurology",
                "Orthopedics", "General Medicine", "Dentistry")) {
            addDepartment(name);
        }
    }

    public Department get(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Department not found."));
    }

    public List<Department> findAll() { return repo.findAll(); }

    private Department addDepartment(String name) throws PersistenceException {
        Department department = new Department(repo.generateId(), name);
        checkNotDuplicate(department);
        save(department);
        return department;
    }

    private void save(Department department) throws PersistenceException {
        repo.save(department);
        notifier.announce(department);
    }


    private void checkNotDuplicate(Department department) {
        boolean exists = repo.findAll().stream().anyMatch(other ->
                !other.getId().equals(department.getId())
                        && other.getName().equalsIgnoreCase(department.getName()));

        if (exists) {
            throw new ValidationException("Department already exists.");
        }
    }
}
