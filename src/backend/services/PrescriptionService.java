package backend.services;

import backend.consultation.Consultation;
import backend.consultation.Prescription;
import backend.hospital.Role;
import backend.pharmacy.InventoryService;
import backend.pharmacy.Medication;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FilePrescriptionRepository;

import java.util.Comparator;
import java.util.List;

public class PrescriptionService {

    public record ItemRequest(String medicationId, String dosage, String frequency,
                              int durationDays, String instructions, int quantity) { }

    private final FilePrescriptionRepository prescriptions;
    private final InventoryService inventory;     // the pharmacy's catalog: "does this medication exist?"
    private final Access access;

    public PrescriptionService(FilePrescriptionRepository prescriptions, InventoryService inventory,
                               Access access) {
        this.prescriptions = prescriptions;
        this.inventory = inventory;
        this.access = access;
    }

    public Prescription get(String prescriptionId) {
        access.requireLogin();
        return prescriptions.findById(prescriptionId)
                .orElseThrow(() -> new NotFoundException("Prescription not found."));
    }

    public List<Prescription> getByConsultation(String consultationId) {
        access.requireRole(Role.DOCTOR, Role.PHARMACIST, Role.ADMINISTRATOR);
        return prescriptions.findByConsultation(consultationId);
    }

    public List<Prescription> getByPatient(String patientId) {
        access.requireRole(Role.DOCTOR, Role.PHARMACIST, Role.ADMINISTRATOR);
        return prescriptions.findByPatient(patientId).stream()
                .sorted(Comparator.comparing(Prescription::getCreatedAt).reversed())
                .toList();
    }

    synchronized Prescription createFor(Consultation consultation, List<ItemRequest> items)
            throws PersistenceException {
        if (items == null || items.isEmpty()) {
            throw new ValidationException("A prescription needs at least one medication.");
        }
        Prescription prescription = new Prescription(prescriptions.generateId(), consultation.getId(),
                consultation.getPatientId(), consultation.getDoctorId());

        for (ItemRequest line : items) {
            if (line == null) {
                throw new ValidationException("A prescription line is missing.");
            }
            Medication medication = inventory.getMedication(line.medicationId());   // NotFoundException if unknown
            if (!medication.isActive()) {
                throw new InvalidOperationException(medication.getName() + " is inactive and cannot be prescribed.");
            }
            // the entity checks dosage, quantity, duplicates, the 20-item limit ...
            prescription.addItem(line.medicationId(), line.dosage(), line.frequency(),
                    line.durationDays(), line.instructions(), line.quantity());
        }
        prescription.requireAtLeastOneItem();
        prescriptions.save(prescription);
        return prescription;
    }
    synchronized boolean discard(String prescriptionId) throws PersistenceException {
        return prescriptions.delete(prescriptionId);
    }
}
