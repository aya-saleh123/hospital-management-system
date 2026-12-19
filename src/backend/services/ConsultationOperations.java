package backend.services;

import backend.consultation.Consultation;
import backend.consultation.MedicalTest;
import backend.consultation.Prescription;
import backend.consultation.TestType;
import backend.consultation.VitalSigns;
import exceptions.PersistenceException;

import java.time.LocalDate;
import java.util.List;

public interface ConsultationOperations {

    Consultation start(String appointmentId, String doctorId) throws PersistenceException;

    Consultation get(String consultationId);

    Consultation saveSymptoms(String consultationId, String symptoms) throws PersistenceException;

    Consultation saveVitals(String consultationId, VitalSigns vitals) throws PersistenceException;

    Consultation saveDiagnosis(String consultationId, String diagnosis) throws PersistenceException;

    Consultation saveNotes(String consultationId, String notes) throws PersistenceException;

    MedicalTest requestTest(String consultationId, TestType type, String name) throws PersistenceException;

    Consultation cancelTest(String consultationId, String testId) throws PersistenceException;

    Consultation recordTestResult(String consultationId, String testId, String result) throws PersistenceException;

    Prescription prescribe(String consultationId, List<PrescriptionService.ItemRequest> items)
            throws PersistenceException;

    Consultation complete(String consultationId) throws PersistenceException;

    Consultation cancel(String consultationId) throws PersistenceException;

    List<Consultation> getHistory(String patientId);

    long countCompletedOn(LocalDate date);

    long countCompletedOn(LocalDate date, String doctorId);
}
