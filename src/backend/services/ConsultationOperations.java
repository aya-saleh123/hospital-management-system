package backend.services;

import backend.consultation.Consultation;
import backend.consultation.MedicalTest;
import backend.consultation.Prescription;
import backend.consultation.TestType;
import backend.consultation.VitalSigns;
import exceptions.PersistenceException;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything the consultation SCREEN may ask for. This is the common face of two classes:
 *   - ConsultationService          : the real rules
 *   - SecuredConsultationService   : the same methods, but it checks the user's role first
 * (Protection Proxy pattern). The panels hold a ConsultationOperations, and Main gives them the
 * secured one, so a screen can never skip the permission check.
 */
public interface ConsultationOperations {

    /** The doctor calls the patient in: opens (or resumes) the consultation of an appointment. */
    Consultation start(String appointmentId, String doctorId) throws PersistenceException;

    Consultation get(String consultationId);

    Consultation saveSymptoms(String consultationId, String symptoms) throws PersistenceException;

    Consultation saveVitals(String consultationId, VitalSigns vitals) throws PersistenceException;

    Consultation saveDiagnosis(String consultationId, String diagnosis) throws PersistenceException;

    Consultation saveNotes(String consultationId, String notes) throws PersistenceException;

    MedicalTest requestTest(String consultationId, TestType type, String name) throws PersistenceException;

    Consultation cancelTest(String consultationId, String testId) throws PersistenceException;

    Consultation recordTestResult(String consultationId, String testId, String result) throws PersistenceException;

    /** Writes the prescription of this visit (only once, at least one medication). */
    Prescription prescribe(String consultationId, List<PrescriptionService.ItemRequest> items)
            throws PersistenceException;

    /** Ends the visit (a diagnosis is required) and completes the appointment. */
    Consultation complete(String consultationId) throws PersistenceException;

    Consultation cancel(String consultationId) throws PersistenceException;

    /** All visits of a patient, newest first. */
    List<Consultation> getHistory(String patientId);

    /** For the dashboard: how many consultations were completed on that day. */
    long countCompletedOn(LocalDate date);

    long countCompletedOn(LocalDate date, String doctorId);
}
