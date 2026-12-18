package backend.search;

import backend.hospital.Patient;

import java.util.List;

public abstract class PatientSearchHandler {
        private PatientSearchHandler next;

        // Chain of Responsibility: the first handler that understands the text answers.
        public PatientSearchHandler setNext(PatientSearchHandler next) {
            this.next = next;
            return next;
        }

        public List<Patient> handle(String text, List<Patient> patients) {
            if (canHandle(text)) {
                return search(text, patients);
            }
            if (next != null) {
                return next.handle(text, patients);
            }
            return List.of();
        }

        protected abstract boolean canHandle(String text);

        protected abstract List<Patient> search(String text, List<Patient> patients);
    }

