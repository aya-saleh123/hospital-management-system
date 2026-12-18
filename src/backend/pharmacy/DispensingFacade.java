package backend.pharmacy;

import backend.consultation.ClinicalValidation;
import backend.consultation.Prescription;
import backend.consultation.PrescriptionItem;
import backend.hospital.Role;
import backend.services.Access;
import backend.services.ChangeNotifier;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileDispensingRepository;
import filehandling.FilePrescriptionRepository;

import java.util.Comparator;
import java.util.List;

/**
 * FACADE pattern (structural). Dispensing touches four subsystems: the prescription, the stock,
 * the medication catalog and the dispensing records. The pharmacy screen only talks to this class
 * and calls ONE method (dispense / dispenseAvailable / reject) instead of coordinating them itself.
 *
 * Every operation follows the same plain steps:
 *   1. check everything (role, prescription, item, quantity, medication, stock) - nothing changes yet,
 *   2. change the stock and the prescription and save them, then save the dispensing record,
 *   3. announce the change so the GUI refreshes.
 */
public class DispensingFacade {

    private final FilePrescriptionRepository prescriptions;
    private final FileDispensingRepository records;
    private final InventoryService inventory;
    private final Access access;
    private final ChangeNotifier notifier;

    public DispensingFacade(FilePrescriptionRepository prescriptions, FileDispensingRepository records,
                            InventoryService inventory, Access access, ChangeNotifier notifier) {
        this.prescriptions = prescriptions;
        this.records = records;
        this.inventory = inventory;
        this.access = access;
        this.notifier = notifier;
    }

    // ---------------- reading ----------------

    /** Prescriptions the pharmacist still has to work on (PENDING or PARTIALLY_DISPENSED), oldest first. */
    public List<Prescription> getPendingPrescriptions() {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        return prescriptions.findOpenForPharmacy().stream()
                .sorted(Comparator.comparing(Prescription::getCreatedAt))
                .toList();
    }

    public Prescription getPrescription(String prescriptionId) {
        access.requireLogin();
        return prescriptions.findById(prescriptionId)
                .orElseThrow(() -> new NotFoundException("Prescription not found."));
    }

    /** Can the remaining quantity of this item be supplied right now? */
    public StockCheck checkAvailability(PrescriptionItem item) {
        return inventory.checkAvailability(item.getMedicationId(), item.getRemainingQuantity());
    }

    /** Every dispensing event of a prescription (audit trail, oldest first). */
    public List<DispensingRecord> getHistory(String prescriptionId) {
        access.requireLogin();
        return records.findByPrescription(prescriptionId).stream()
                .sorted(Comparator.comparing(DispensingRecord::getDispensedAt))
                .toList();
    }

    /** What billing should charge for medication on this prescription (only what was really handed over). */
    public double getDispensedTotal(String prescriptionId) {
        return getHistory(prescriptionId).stream().mapToDouble(DispensingRecord::getLineTotal).sum();
    }

    // ---------------- dispensing ----------------

    /** Dispense exactly {@code quantity}. Less than what is owed = partial fulfillment. */
    public synchronized DispensingRecord dispense(String prescriptionId, String itemId, int quantity)
            throws PersistenceException {
        return doDispense(prescriptionId, itemId, quantity, null);
    }

    /** Give whatever stock allows (up to what is owed). Recorded as PARTIAL/SHORTAGE if stock is short. */
    public synchronized DispensingRecord dispenseAvailable(String prescriptionId, String itemId)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);
        PrescriptionItem item = findItem(requireOpen(prescriptionId), itemId);
        int owed = item.getRemainingQuantity();
        int inStock = inventory.getStock(item.getMedicationId()).getQuantity();
        if (inStock == 0) {
            throw new InvalidOperationException("Out of stock: wait for new stock or reject this medication.");
        }
        int give = Math.min(owed, inStock);
        return doDispense(prescriptionId, itemId, give, give < owed ? RejectionReason.SHORTAGE : null);
    }

    /** Refuse a medication that has not been touched yet (no stock, restricted ...). */
    public synchronized DispensingRecord reject(String prescriptionId, String itemId, RejectionReason reason)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);

        // 1. checks
        if (reason == null) {
            throw new ValidationException("A rejection reason is required.");
        }
        Prescription prescription = requireOpen(prescriptionId);
        PrescriptionItem item = findItem(prescription, itemId);
        if (!item.isPending()) {
            throw new InvalidOperationException("Only a medication that was not touched yet can be rejected.");
        }
        Medication medication = inventory.getMedication(item.getMedicationId());
        DispensingRecord record = new DispensingRecord(records.generateId(), prescriptionId, itemId,
                medication.getId(), item.getRemainingQuantity(), 0, DispenseStatus.REJECTED, reason,
                access.getUser().getId(), medication.getUnitPrice());

        // 2. change and save
        prescription.rejectItem(itemId);
        prescriptions.save(prescription);
        records.save(record);

        // 3. announce
        notifier.announce(prescription);
        notifier.announce(record);
        return record;
    }

    // ---------------- the shared workflow ----------------

    private DispensingRecord doDispense(String prescriptionId, String itemId, int quantity, RejectionReason reason)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);

        // 1. checks - nothing is changed until all of them pass
        ClinicalValidation.requirePositive(quantity, "Quantity to dispense");
        Prescription prescription = requireOpen(prescriptionId);
        PrescriptionItem item = findItem(prescription, itemId);
        if (item.isFinished()) {
            throw new InvalidOperationException("This medication is already " + item.getDispenseStatus() + ".");
        }
        int owed = item.getRemainingQuantity();
        if (quantity > owed) {
            throw new InvalidOperationException("Cannot dispense " + quantity + ": only " + owed + " left to dispense.");
        }
        Medication medication = inventory.requireActive(item.getMedicationId());
        int inStock = inventory.getStock(medication.getId()).getQuantity();
        if (quantity > inStock) {
            throw new InvalidOperationException("Cannot dispense " + quantity + ": only " + inStock + " in stock.");
        }

        DispenseStatus status = (quantity == owed) ? DispenseStatus.FULL : DispenseStatus.PARTIAL;
        DispensingRecord record = new DispensingRecord(records.generateId(), prescriptionId, itemId,
                medication.getId(), owed, quantity, status, reason,
                access.getUser().getId(), medication.getUnitPrice());

        // 2. change and save: stock -> prescription -> record
        inventory.removeStock(medication.getId(), quantity);
        prescription.recordDispensing(itemId, quantity);
        prescriptions.save(prescription);
        records.save(record);

        // 3. announce
        notifier.announce(prescription);
        notifier.announce(record);
        notifier.announce(inventory.getStock(medication.getId()));
        return record;
    }

    // ---------------- helpers ----------------

    private Prescription requireOpen(String prescriptionId) {
        Prescription prescription = getPrescription(prescriptionId);
        if (!prescription.getStatus().isOpenForPharmacy()) {
            throw new InvalidOperationException("This prescription is already " + prescription.getStatus() + ".");
        }
        return prescription;
    }

    private PrescriptionItem findItem(Prescription prescription, String itemId) {
        return prescription.getItems().stream()
                .filter(i -> i.getItemId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Prescription item not found."));
    }
}
