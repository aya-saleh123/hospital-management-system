package backend.search;

import backend.hospital.Patient;
import exceptions.HospitalExceptions;

import java.util.List;

public class SearchByName extends PatientSearchHandler {

    protected boolean canHandle(String text) {
        return true;
    }


    protected List<Patient> search(String text, List<Patient> patients) {
        String lowCase=text.toLowerCase();
        return patients.stream()
                .filter(patient -> patient.getName().toLowerCase().contains(lowCase))
                .toList();
    }
}
