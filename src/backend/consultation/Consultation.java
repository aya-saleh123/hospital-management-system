package backend.consultation;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.ValidationException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class Consultation extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "CON";

    private final String appointmentId;
    private final String patientId;
    private final String doctorId;

    private String symptoms = "";
    private VitalSigns vitals;
    private String diagnosis = "";
    private String notes = "";
    private final List<MedicalTest> tests = new ArrayList<>();
    private String prescriptionId;

    private ConsultationStatus status = ConsultationStatus.IN_PROGRESS;
    private LocalDateTime completedAt;

    public Consultation(String id, String appointmentId, String patientId, String doctorId) {
        super(id);
        this.appointmentId = Validations.validateId(appointmentId);
        this.patientId = Validations.validateId(patientId);
        this.doctorId = Validations.validateId(doctorId);
    }

    public void recordSymptoms(String text) {
        requireEditable();
        this.symptoms = ClinicalValidation.requireText(text, "Symptoms", 500);
    }

    public void recordVitals(VitalSigns newVitals) {
        requireEditable();
        if (newVitals == null) {
            throw new ValidationException("Vital signs are required.");
        }
        this.vitals = newVitals;
    }

    public void recordDiagnosis(String text) {
        requireEditable();
        this.diagnosis = ClinicalValidation.requireText(text, "Diagnosis", 300);
    }

    public void recordNotes(String text) {
        requireEditable();
        this.notes = ClinicalValidation.optionalText(text, "Notes", 2000);
    }

    public String nextTestId() {
        return getId() + "-T" + (tests.size() + 1);
    }

    public void addTest(MedicalTest test) {
        requireEditable();
        if (test == null) {
            throw new ValidationException("Test is required.");
        }
        if (tests.stream().anyMatch(t -> t.getTestId().equals(test.getTestId()))) {
            throw new ValidationException("This test was already requested.");
        }
        tests.add(test);
    }

    public void recordTestResult(String testId, String result) {
        if (status == ConsultationStatus.CANCELLED) {
            throw new InvalidOperationException("This consultation was cancelled.");
        }
        findTest(testId).recordResult(result);
    }

    public void cancelTest(String testId) {
        requireEditable();
        findTest(testId).cancel();
    }

    private MedicalTest findTest(String testId) {
        return tests.stream()
                .filter(t -> t.getTestId().equals(testId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("Test not found in this consultation."));
    }


    public void attachPrescription(String newPrescriptionId) {
        requireEditable();
        if (prescriptionId != null) {
            throw new InvalidOperationException("This consultation already has a prescription.");
        }
        this.prescriptionId = Validations.validateId(newPrescriptionId);
    }


    public void complete() {
        requireEditable();
        if (diagnosis.isEmpty()) {
            throw new ValidationException("A diagnosis is required to complete the consultation.");
        }
        changeStatus(ConsultationStatus.COMPLETED);
        completedAt = LocalDateTime.now();
    }

    public void cancel() {
        requireEditable();
        changeStatus(ConsultationStatus.CANCELLED);
    }

    private void changeStatus(ConsultationStatus next) {
        if (!status.canMoveTo(next)) {   // the rule lives in the enum
            throw new InvalidOperationException("A " + status + " consultation cannot become " + next + ".");
        }
        status = next;
    }

    private void requireEditable() {
        if (status.isFinished()) {
            throw new InvalidOperationException("This consultation is " + status + " and can no longer be changed.");
        }
    }

    public double getTestsTotal() {
        return tests.stream()
                .filter(t -> t.getStatus() != TestStatus.CANCELLED)
                .mapToDouble(MedicalTest::getPrice)
                .sum();
    }

    public String getAppointmentId() { return appointmentId; }
    public String getPatientId() { return patientId; }
    public String getDoctorId() { return doctorId; }
    public String getSymptoms() { return symptoms; }
    public VitalSigns getVitals() { return vitals; }
    public String getDiagnosis() { return diagnosis; }
    public String getNotes() { return notes; }
    public String getPrescriptionId() { return prescriptionId; }
    public ConsultationStatus getStatus() { return status; }
    public LocalDateTime getCompletedAt() { return completedAt; }

    public List<MedicalTest> getTests() { return Collections.unmodifiableList(tests); }
}
