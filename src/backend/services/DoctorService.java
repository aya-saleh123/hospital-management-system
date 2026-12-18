package backend.services;

import backend.hospital.Doctor;
import backend.hospital.Role;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileDepartmentRepository;
import filehandling.FileDoctorRepository;

import java.util.List;
import java.util.function.Consumer;

public class DoctorService {
    private final FileDoctorRepository repo;
    private final FileDepartmentRepository departments;
    private final Access access;
    private final ChangeNotifier notifier;

    public DoctorService(FileDoctorRepository repo, FileDepartmentRepository departments,
                         Access access, ChangeNotifier notifier) {
        this.repo = repo;
        this.departments = departments;
        this.access = access;
        this.notifier = notifier;
    }

    public synchronized Doctor add(String name, String phone, String departmentId,
                                   String specialty, double fee, int minutes)
            throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);

        Doctor doctor = new Doctor(repo.generateId(), name, phone, departmentId,
                specialty, fee, minutes, true);
        checkDepartmentExists(doctor);
        checkPhoneNotUsed(doctor);
        save(doctor);
        return doctor;
    }

    /**
     * Creates the professional profile used by public doctor self-registration.
     * This method deliberately creates only the doctor record; UserService links it
     * to the credentials and rolls it back if account persistence fails.
     */
    synchronized Doctor registerOwnProfile(String name, String phone, String departmentId,
                                                   String specialty, double fee, int minutes)
            throws PersistenceException {
        Doctor doctor = new Doctor(repo.generateId(), name, phone, departmentId,
                specialty, fee, minutes, true);
        checkDepartmentExists(doctor);
        checkPhoneNotUsed(doctor);
        save(doctor);
        return doctor;
    }

    /** Applies the edit to a COPY; the stored doctor only changes if every check and the save succeed. */
    public synchronized Doctor update(String id, Consumer<Doctor> edit) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        Doctor copy = EntityCopier.copyOf(get(id));
        edit.accept(copy);
        checkDepartmentExists(copy);
        checkPhoneNotUsed(copy);
        save(copy);
        return copy;
    }

    public synchronized void activate(String id) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        Doctor doctor = get(id);
        doctor.activate();
        try {
            save(doctor);
        } catch (PersistenceException e) {
            doctor.deactivate();
            throw e;
        }
    }

    public synchronized void deactivate(String id) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        Doctor doctor = get(id);
        doctor.deactivate();
        try {
            save(doctor);
        } catch (PersistenceException e) {
            doctor.activate();
            throw e;
        }
    }


    /** Rollback hook used only when the paired doctor account could not be saved. */
    synchronized void removeUnlinkedRegistration(String id) throws PersistenceException {
        repo.delete(id);
    }

    public Doctor requireActive(String id) {
        Doctor doctor = get(id);
        if (!doctor.isActive()) {
            throw new InvalidOperationException("Doctor is inactive.");
        }
        return doctor;
    }

    public Doctor get(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Doctor not found."));
    }

    public List<Doctor> findAll() { return repo.findAll(); }

    public List<Doctor> findByDepartment(String departmentId) {
        return repo.findByDepartment(departmentId);
    }

    private void save(Doctor doctor) throws PersistenceException {
        repo.save(doctor);
        notifier.announce(doctor);
    }

    private void checkDepartmentExists(Doctor doctor) {
        if (departments.findById(doctor.getDepartmentId()).isEmpty()) {
            throw new ValidationException("Choose an existing department.");
        }
    }

    private void checkPhoneNotUsed(Doctor doctor) {
        boolean used = repo.findAll().stream().anyMatch(other ->
                !other.getId().equals(doctor.getId()) && other.getPhone().equals(doctor.getPhone()));

        if (used) {
            throw new ValidationException("Another doctor already has this phone number.");
        }
    }
}
