package backend.consultation;
import backend.hospital.Entity;
import backend.hospital.Validations;
import exceptions.ValidationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MedicalRecord extends Entity {
    private static final long serialVersionUID = 1L;

    private final String patientId;
    private final List<String> allergies = new ArrayList<>();
    private final List<String> consultationIds = new ArrayList<>();

    public static String idFor(String patientId) {
        return "MR-" + Validations.validateId(patientId);
    }

    public MedicalRecord(String patientId) {
        super(idFor(patientId));
        this.patientId = Validations.validateId(patientId);
    }

    public void addAllergy(String allergy) {
        String clean = ClinicalValidation.requireText(allergy, "Allergy", 60);
        if (hasAllergy(clean)) {
            throw new ValidationException("This allergy is already listed.");
        }
        allergies.add(clean);
    }

    public boolean removeAllergy(String allergy) {
        return allergies.removeIf(a -> a.equalsIgnoreCase(allergy == null ? "" : allergy.trim()));
    }

    public boolean hasAllergy(String allergy) {
        return allergies.stream().anyMatch(a -> a.equalsIgnoreCase(allergy == null ? "" : allergy.trim()));
    }

    public void addConsultation(String consultationId) {
        String clean = Validations.validateId(consultationId);
        if (!consultationIds.contains(clean)) {
            consultationIds.add(clean);
        }
    }

    public String getPatientId() { return patientId; }

    public List<String> getAllergies() { return Collections.unmodifiableList(allergies); }
    public List<String> getConsultationIds() { return Collections.unmodifiableList(consultationIds); }
}
