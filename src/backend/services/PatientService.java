package backend.services;

import backend.hospital.Patient;
import backend.hospital.Role;
import backend.search.PatientSearchHandler;
import backend.search.SearchById;
import backend.search.SearchByName;
import backend.search.SearchByPhone;
import exceptions.NotFoundException;
import exceptions.ValidationException;
import exceptions.PersistenceException;
import filehandling.FilePatientRepository;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

public class PatientService {
    private final FilePatientRepository repo;
    private final Access access;
    private final ChangeNotifier notifier;
    private final PatientSearchHandler searchChain = buildSearchChain();

    public PatientService(FilePatientRepository repo, Access access, ChangeNotifier notifier) {
        this.repo = repo;
        this.access = access;
        this.notifier = notifier;
    }

    // Registers a new patient. build() checks every field, so bad data never gets saved.
    public synchronized Patient register(Patient.Builder builder) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        Patient patient = builder.id(repo.generateId()).build();
        checkNotDuplicate(patient);
        save(patient);
        return patient;
    }


    /** Applies the edit to a COPY; the stored patient only changes if every check and the save succeed. */
    public synchronized Patient update(String id, Consumer<Patient> edit) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        Patient copy = EntityCopier.copyOf(get(id));
        edit.accept(copy);
        checkNotDuplicate(copy);
        save(copy);
        return copy;
    }

    public synchronized void activate(String id) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        Patient patient = get(id);
        patient.activate();
        try {
            save(patient);
        } catch (PersistenceException e) {
            patient.deactivate();
            throw e;
        }
    }

    public synchronized void deactivate(String id) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        Patient patient = get(id);
        patient.deactivate();
        try {
            save(patient);
        } catch (PersistenceException e) {
            patient.activate();
            throw e;
        }
    }

    public Patient get(String id) {
        access.requireLogin();
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Patient not found."));
    }


    public List<Patient> search(String text) {
        access.requireLogin();
        String clean = text == null ? "" : text.trim();
        return searchChain.handle(clean, repo.findAll()).stream()
                .sorted(Comparator.comparing(Patient::getName))
                .toList();
    }


    private static PatientSearchHandler buildSearchChain() {
        PatientSearchHandler idSearch = new SearchById();
        idSearch.setNext(new SearchByPhone()).setNext(new SearchByName());
        return idSearch;
    }

    private void save(Patient patient) throws PersistenceException {
        repo.save(patient);
        notifier.announce(patient);
    }

    private void checkNotDuplicate(Patient patient) {
        boolean exists = repo.findAll().stream().anyMatch(other ->
                !other.getId().equals(patient.getId())
                        && other.getName().equalsIgnoreCase(patient.getName())
                        && other.getPhone().equals(patient.getPhone())
                        && other.getDateOfBirth().equals(patient.getDateOfBirth()));

        if (exists) {
            throw new ValidationException("This patient is already registered.");
        }
    }
}
