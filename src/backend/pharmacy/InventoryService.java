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

/**
 * Medication catalog + stock levels (the "Pharmacy & Inventory" screen).
 * Dispensing is NOT here - that is DispensingFacade (single responsibility).
 * Same style as DoctorService/PatientService: repositories + Access + ChangeNotifier,
 * synchronized writes, role check first, check the input, change, save, announce.
 */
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

    // ---------------- catalog + stock management (pharmacist / admin) ----------------

    public synchronized Medication addMedication(String name, String category, double unitPrice,
                                                 int quantity, int reorderLevel)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        return create(name, category, unitPrice, quantity, reorderLevel);
    }

    /** Edit name / category / price. */
    public synchronized Medication updateMedication(String id, String name, String category, double unitPrice)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        Medication medication = getMedication(id);
        checkNameNotUsed(id, name);
        medication.update(name, category, unitPrice);     // checks all values before changing anything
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

    /** "+ Add Stock" button. */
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

    // ---------------- reading (any logged-in user, e.g. a doctor checking before prescribing) ----------------

    public Medication getMedication(String id) {
        access.requireLogin();
        return medications.findById(id).orElseThrow(() -> new NotFoundException("Medication not found."));
    }

    public InventoryItem getStock(String medicationId) {
        access.requireLogin();
        return stock.findByMedication(medicationId)
                .orElseThrow(() -> new NotFoundException("No stock record for this medication."));
    }

    /** Table rows, optionally filtered by a name search, sorted by name. */
    public List<InventoryRow> list(String searchText) {
        access.requireLogin();
        return medications.findByName(searchText).stream()
                .map(m -> new InventoryRow(m, getStock(m.getId())))
                .sorted(Comparator.comparing(InventoryRow::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** Dashboard "low-stock medication": active medications that are low or out of stock. */
    public List<InventoryRow> getLowStock() {
        return list("").stream()
                .filter(r -> r.medication().isActive() && r.status() != StockStatus.IN_STOCK)
                .toList();
    }

    /** "Do we have enough?" - lets the GUI show availability before dispensing. */
    public StockCheck checkAvailability(String medicationId, int quantity) {
        return new StockCheck(medicationId, quantity, getStock(medicationId).getQuantity());
    }

    // ---------------- used only by DispensingFacade (package-private on purpose) ----------------

    Medication requireActive(String medicationId) {
        Medication medication = getMedication(medicationId);
        if (!medication.isActive()) {
            throw new InvalidOperationException(medication.getName() + " is inactive and cannot be dispensed.");
        }
        return medication;
    }

    /** Takes units out of stock after a dispensing. InventoryItem.remove() refuses to go below 0. */
    synchronized void removeStock(String medicationId, int quantity) throws PersistenceException {
        InventoryItem item = getStock(medicationId);
        item.remove(quantity);
        stock.save(item);
    }

    // ---------------- startup helper ----------------

    /** Called once at startup (like UserService.createDefaultAdminIfMissing) so the demo is not empty. */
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

    // ---------------- private helpers ----------------

    private Medication create(String name, String category, double unitPrice, int quantity, int reorderLevel)
            throws PersistenceException {
        Medication medication = new Medication(medications.generateId(), name, category, unitPrice);
        checkNameNotUsed(medication.getId(), medication.getName());
        InventoryItem item = new InventoryItem(medication.getId(), quantity, reorderLevel);

        // The stock row is saved first: a stock row without a medication is never shown (the table is
        // built from the medications), but a medication without stock would break the table.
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
