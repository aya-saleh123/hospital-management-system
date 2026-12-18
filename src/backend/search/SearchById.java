package backend.search;

import backend.hospital.*;

import java.util.List;

public class SearchById extends PatientSearchHandler {


    @Override
    protected boolean canHandle(String text) {
        return text.matches("(?i)" + Patient.ID_PREFIX + "-\\d{1,4}");
    }

    @Override
    protected List<Patient> search(String text, List<Patient> patients) {
        int number = Integer.parseInt(text.substring(text.indexOf('-') + 1));
        String id = String.format("%s-%04d", Patient.ID_PREFIX, number);   // P-1 becomes P-0001
        return patients.stream()
                .filter(patient -> patient.getId().equals(id))
                .toList();

    }
}
