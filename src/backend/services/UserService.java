package backend.services;

import backend.hospital.Role;
import backend.hospital.User;
import backend.hospital.Doctor;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileUserRepository;

import java.util.List;

public class UserService {
    private final FileUserRepository repo;
    private final Access access;
    private final ChangeNotifier notifier;

    public UserService(FileUserRepository repo, Access access, ChangeNotifier notifier) {
        this.repo = repo;
        this.access = access;
        this.notifier = notifier;
    }

    public synchronized User createUser(String username, String password, Role role)
            throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        return addUser(username, password, role);
    }

    /** Gives a login to a doctor profile that was added without one. */
    public synchronized User createDoctorLogin(String doctorId, String username, String password,
                                               DoctorService doctorService) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        Doctor doctor = doctorService.get(doctorId);
        if (hasLogin(doctor.getId())) {
            throw new InvalidOperationException("This doctor already has a login.");
        }
        User user = new User(repo.generateId(), username, password, Role.DOCTOR, true, doctor.getId());
        if (repo.findByUsername(user.getUsername()).isPresent()) {
            throw new ValidationException("Username already taken.");
        }
        save(user);
        return user;
    }

    public boolean hasLogin(String doctorId) {
        return repo.findAll().stream().anyMatch(u -> doctorId.equals(u.getDoctorId()));
    }

    /** Public registration is intentionally restricted to the DOCTOR role. */
    public synchronized User registerDoctorAccount(String username, String password,
            String name, String phone, String departmentId, String specialty,
            double fee, int minutes, DoctorService doctorService) throws PersistenceException {
        if (repo.findByUsername(username).isPresent()) {
            throw new ValidationException("Username already taken.");
        }
        Doctor doctor = doctorService.registerOwnProfile(name, phone, departmentId, specialty, fee, minutes);
        try {
            User user = new User(repo.generateId(), username, password, Role.DOCTOR, true, doctor.getId());
            save(user);
            return user;
        } catch (RuntimeException | PersistenceException ex) {
            try { doctorService.removeUnlinkedRegistration(doctor.getId()); }
            catch (PersistenceException rollback) { ex.addSuppressed(rollback); }
            throw ex;
        }
    }

    // Called once when the program starts, so there is always someone who can log in
    public synchronized void createDefaultAdminIfMissing() throws PersistenceException {
        if (repo.findAll().stream().noneMatch(user -> user.getRole() == Role.ADMINISTRATOR)) {
            addUser("admin", "admin123", Role.ADMINISTRATOR);
        }
    }

    public boolean login(String username, String password) {
        User found = repo.findByUsername(username)
                .filter(user -> user.isActive() && user.passwordMatches(password))
                .orElse(null);
        if (found != null && found.hasPlainTextPassword()) found = upgradePassword(found);
        access.setUser(found);
        return found != null;
    }

    /** Accounts from older data files: hash the password at the first login. If saving fails, try next time. */
    private synchronized User upgradePassword(User user) {
        User copy = EntityCopier.copyOf(user);
        copy.protectPassword();
        try {
            repo.save(copy);
            return copy;
        } catch (PersistenceException e) {
            return user;
        }
    }

    public void logout() { access.setUser(null); }

    public synchronized void activate(String id) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        User user = get(id);
        user.activate();
        try {
            save(user);
        } catch (PersistenceException e) {
            user.deactivate();
            throw e;
        }
    }

    public synchronized void deactivate(String id) throws PersistenceException {
        access.requireRole(Role.ADMINISTRATOR);
        if (access.getUser().getId().equals(id)) {
            throw new InvalidOperationException("You cannot deactivate your own account.");
        }
        User user = get(id);
        user.deactivate();
        try {
            save(user);
        } catch (PersistenceException e) {
            user.activate();
            throw e;
        }
    }

    public List<User> findAll() {
        access.requireRole(Role.ADMINISTRATOR);
        return repo.findAll();
    }

    private User get(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("User not found."));
    }

    private User addUser(String username, String password, Role role) throws PersistenceException {
        if (role == Role.DOCTOR) {
            throw new ValidationException("Doctor accounts must be created through doctor registration.");
        }
        User user = new User(repo.generateId(), username, password, role, true);  // checks the fields
        if (repo.findByUsername(user.getUsername()).isPresent()) {
            throw new ValidationException("Username already taken.");
        }
        save(user);
        return user;
    }

    private void save(User user) throws PersistenceException {
        repo.save(user);
        notifier.announce(user);
    }
}
