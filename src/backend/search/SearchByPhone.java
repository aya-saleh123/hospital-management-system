package backend.search;

import backend.hospital.Patient;

import java.util.List;

public class SearchByPhone extends PatientSearchHandler {

    @Override
    protected boolean canHandle(String text) {
        return text.matches("[0-9][0-9\\s-]*");
    }

    @Override
    protected List<Patient> search(String text, List<Patient> patients) {
        String digits = text.replaceAll("[\\s-]", "");
        return patients.stream()
                .filter(patient -> patient.getPhone().contains(digits))
                .toList();
    }
}