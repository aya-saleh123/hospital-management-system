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


    public StockCheck checkAvailability(PrescriptionItem item) {
        return inventory.checkAvailability(item.getMedicationId(), item.getRemainingQuantity());
    }


    public List<DispensingRecord> getHistory(String prescriptionId) {
        access.requireLogin();
        return records.findByPrescription(prescriptionId).stream()
                .sorted(Comparator.comparing(DispensingRecord::getDispensedAt))
                .toList();
    }


    public double getDispensedTotal(String prescriptionId) {
        return getHistory(prescriptionId).stream().mapToDouble(DispensingRecord::getLineTotal).sum();
    }


    public synchronized DispensingRecord dispense(String prescriptionId, String itemId, int quantity)
            throws PersistenceException {
        return doDispense(prescriptionId, itemId, quantity, null);
    }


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

    public synchronized DispensingRecord reject(String prescriptionId, String itemId, RejectionReason reason)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);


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


        prescription.rejectItem(itemId);
        prescriptions.save(prescription);
        records.save(record);


        notifier.announce(prescription);
        notifier.announce(record);
        return record;
    }



    private DispensingRecord doDispense(String prescriptionId, String itemId, int quantity, RejectionReason reason)
            throws PersistenceException {
        access.requireRole(Role.PHARMACIST, Role.ADMINISTRATOR);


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


        inventory.removeStock(medication.getId(), quantity);
        prescription.recordDispensing(itemId, quantity);
        prescriptions.save(prescription);
        records.save(record);

        notifier.announce(prescription);
        notifier.announce(record);
        notifier.announce(inventory.getStock(medication.getId()));
        return record;
    }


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
