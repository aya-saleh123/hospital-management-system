package backend.pharmacy;

import backend.hospital.Role;
import backend.hospital.Validations;
import backend.services.Access;
import backend.services.ChangeNotifier;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileInventoryRepository;
import filehandling.FileMedicationRepository;

import java.util.Comparator;
import java.util.List;


public class InventoryService {
    private final FileMedicationRepository medications;
    private final FileInventoryRepository stock;
    private final Access access;
    private final ChangeNotifier notifier;

    public InventoryService(FileMedicationRepository medications, FileInventoryRepository stock,
                            Access access, ChangeNotifier notifier) {
        this.medications = medications;
        this.stock = stock;
        this.access = access;
        this.notifier = notifier;
    }



    public synchronized Medication addMedication(String name, String category, double unitPrice,
                                                 int quantity, int reorderLevel)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        return create(name, category, unitPrice, quantity, reorderLevel);
    }

    public synchronized Medication updateMedication(String id, String name, String category, double unitPrice)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        Medication medication = getMedication(id);
        checkNameNotUsed(id, name);
        medication.update(name, category, unitPrice);
        save(medication);
        return medication;
    }

    public synchronized void activateMedication(String id) throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        Medication medication = getMedication(id);
        medication.activate();
        try {
            save(medication);
        } catch (PersistenceException e) {
            medication.deactivate();
            throw e;
        }
    }

    public synchronized void deactivateMedication(String id) throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        Medication medication = getMedication(id);
        medication.deactivate();
        try {
            save(medication);
        } catch (PersistenceException e) {
            medication.activate();
            throw e;
        }
    }

    public synchronized InventoryItem addStock(String medicationId, int quantity) throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        InventoryItem item = getStock(medicationId);
        item.add(quantity);
        stock.save(item);
        notifier.announce(item);
        return item;
    }

    public synchronized InventoryItem setReorderLevel(String medicationId, int level) throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        InventoryItem item = getStock(medicationId);
        item.setReorderLevel(level);
        stock.save(item);
        notifier.announce(item);
        return item;
    }


    public Medication getMedication(String id) {
        access.requireLogin();
        return medications.findById(id).orElseThrow(() -> new NotFoundException("Medication not found."));
    }

    public InventoryItem getStock(String medicationId) {
        access.requireLogin();
        return stock.findByMedication(medicationId)
                .orElseThrow(() -> new NotFoundException("No stock record for this medication."));
    }


    public List<InventoryRow> list(String searchText) {
        access.requireLogin();
        return medications.findByName(searchText).stream()
                .map(m -> new InventoryRow(m, getStock(m.getId())))
                .sorted(Comparator.comparing(InventoryRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public List<InventoryRow> getLowStock() {
        return list("").stream()
                .filter(r -> r.medication().isActive() && r.status() != StockStatus.IN_STOCK)
                .toList();
    }

    public StockCheck checkAvailability(String medicationId, int quantity) {
        return new StockCheck(medicationId, quantity, getStock(medicationId).getQuantity());
    }


    Medication requireActive(String medicationId) {
        Medication medication = getMedication(medicationId);
        if (!medication.isActive()) {
            throw new InvalidOperationException(medication.getName() + " is inactive and cannot be dispensed.");
        }
        return medication;
    }

    synchronized void removeStock(String medicationId, int quantity) throws PersistenceException {
        InventoryItem item = getStock(medicationId);
        item.remove(quantity);
        stock.save(item);
    }

    public synchronized void seedDemoMedicationsIfEmpty() throws PersistenceException {
        if (!medications.findAll().isEmpty()) {
            return;
        }
        create("Paracetamol 500mg", "Analgesic", 8, 120, 30);
        create("Amoxicillin 250mg", "Antibiotic", 24, 50, 25);
        create("Ibuprofen 400mg", "NSAID", 12, 18, 20);
        create("Insulin Glargine", "Diabetes", 340, 8, 10);
        create("Salbutamol Inhaler", "Respiratory", 95, 35, 10);
        create("Omeprazole 20mg", "Gastro", 18, 0, 15);
    }



    private Medication create(String name, String category, double unitPrice, int quantity, int reorderLevel)
            throws PersistenceException {
        Medication medication = new Medication(medications.generateId(), name, category, unitPrice);
        checkNameNotUsed(medication.getId(), medication.getName());
        InventoryItem item = new InventoryItem(medication.getId(), quantity, reorderLevel);

        stock.save(item);
        save(medication);
        notifier.announce(item);
        return medication;
    }

    private void save(Medication medication) throws PersistenceException {
        medications.save(medication);
        notifier.announce(medication);
    }

    private void checkNameNotUsed(String ownId, String name) {
        String clean = Validations.cleanSpaces(name);
        boolean used = medications.findAll().stream().anyMatch(other ->
                !other.getId().equals(ownId) && other.getName().equalsIgnoreCase(clean));
        if (used) {
            throw new ValidationException("A medication with this name already exists.");
        }
    }
}
