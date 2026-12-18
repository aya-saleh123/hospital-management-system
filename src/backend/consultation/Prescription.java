package backend.consultation;
import backend.hospital.Entity;
import backend.hospital.Validations;
import backend.pharmacy.DispenseStatus;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.ValidationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Prescription extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "RX";
    private static final int MAX_ITEMS = 20;

    private final String consultationId;
    private final String patientId;
    private final String doctorId;
    private final List<PrescriptionItem> items = new ArrayList<>();
    private PrescriptionStatus status = PrescriptionStatus.PENDING;

    public Prescription(String id, String consultationId, String patientId, String doctorId) {
        super(id);
        this.consultationId = Validations.validateId(consultationId);
        this.patientId = Validations.validateId(patientId);
        this.doctorId = Validations.validateId(doctorId);
    }

    public PrescriptionItem addItem(String medicationId, String dosage, String frequency,
                                    int durationDays, String instructions, int quantity) {
        if (status != PrescriptionStatus.PENDING || items.stream().anyMatch(i -> !i.isPending())) {
            throw new InvalidOperationException("The pharmacy already started: no medication can be added.");
        }
        if (items.size() >= MAX_ITEMS) {
            throw new ValidationException("A prescription can have at most " + MAX_ITEMS + " medications.");
        }
        String cleanMedicationId = Validations.validateId(medicationId);
        if (items.stream().anyMatch(i -> i.getMedicationId().equals(cleanMedicationId))) {
            throw new ValidationException("This medication is already in the prescription.");
        }
        PrescriptionItem item = new PrescriptionItem(getId() + "-" + (items.size() + 1),
                cleanMedicationId, dosage, frequency, durationDays, instructions, quantity);
        items.add(item);
        return item;
    }

    public void requireAtLeastOneItem() {
        if (items.isEmpty()) {
            throw new ValidationException("A prescription needs at least one medication.");
        }
    }

    public void recordDispensing(String itemId, int qty) {
        findItem(itemId).recordDispensing(qty);
        refreshStatus();
    }

    public void rejectItem(String itemId) {
        findItem(itemId).reject();
        refreshStatus();
    }

    private void refreshStatus() {
        boolean allRejected = items.stream()
                .allMatch(i -> i.getDispenseStatus() == DispenseStatus.REJECTED);
        boolean allFinished = items.stream().allMatch(PrescriptionItem::isFinished);
        boolean anyGiven = items.stream().anyMatch(i -> i.getDispensedQty() > 0);

        if (allRejected) {
            status = PrescriptionStatus.REJECTED;
        } else if (allFinished) {
            status = PrescriptionStatus.DISPENSED;
        } else if (anyGiven) {
            status = PrescriptionStatus.PARTIALLY_DISPENSED;
        } else {
            status = PrescriptionStatus.PENDING;
        }
    }

    private PrescriptionItem findItem(String itemId) {
        return items.stream()
                .filter(i -> i.getItemId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Prescription item not found."));
    }

    public String getConsultationId() { return consultationId; }
    public String getPatientId() { return patientId; }
    public String getDoctorId() { return doctorId; }
    public PrescriptionStatus getStatus() { return status; }

    public List<PrescriptionItem> getItems() { return Collections.unmodifiableList(items); }
}
