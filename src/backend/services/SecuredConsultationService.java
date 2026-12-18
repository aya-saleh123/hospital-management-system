package backend.services;

import backend.consultation.Consultation;
import backend.consultation.MedicalTest;
import backend.consultation.Prescription;
import backend.consultation.TestType;
import backend.consultation.VitalSigns;
import backend.hospital.Role;
import exceptions.PersistenceException;

import java.time.LocalDate;
import java.util.List;

/**
 * /////////////////STRUCTURAL PATTERN: Protection Proxy.///////////////
 *
 * It looks exactly like ConsultationService (same interface) and stands in front of it.
 * Every method does two things: 1) ask Access whether the logged-in user may do it,
 * 2) if yes, pass the call to the real service.
 *
 * Problem it solves: without it, either every service method repeats a role check (and one gets
 * forgotten), or the GUI does the checking (and can be bypassed). Here the rule is written once,
 * and ConsultationService stays only about consultations (single responsibility).
 */
public class SecuredConsultationService implements ConsultationOperations {
    private final ConsultationOperations real;
    private final Access access;

    public SecuredConsultationService(ConsultationOperations real, Access access) {
        this.real = real;
        this.access = access;
    }

    @Override
    public Consultation start(String appointmentId, String doctorId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnDoctor(doctorId);
        return real.start(appointmentId, doctorId);
    }

    @Override
    public Consultation get(String consultationId) {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        Consultation consultation = real.get(consultationId);
        if (access.getUser().getRole() == Role.DOCTOR) requireOwnConsultation(consultation);
        return consultation;
    }

    @Override
    public Consultation saveSymptoms(String consultationId, String symptoms) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.saveSymptoms(consultationId, symptoms);
    }

    @Override
    public Consultation saveVitals(String consultationId, VitalSigns vitals) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.saveVitals(consultationId, vitals);
    }

    @Override
    public Consultation saveDiagnosis(String consultationId, String diagnosis) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.saveDiagnosis(consultationId, diagnosis);
    }

    @Override
    public Consultation saveNotes(String consultationId, String notes) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.saveNotes(consultationId, notes);
    }

    @Override
    public MedicalTest requestTest(String consultationId, TestType type, String name) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.requestTest(consultationId, type, name);
    }

    @Override
    public Consultation cancelTest(String consultationId, String testId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.cancelTest(consultationId, testId);
    }

    @Override
    public Consultation recordTestResult(String consultationId, String testId, String result)
            throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.recordTestResult(consultationId, testId, result);
    }

    @Override
    public Prescription prescribe(String consultationId, List<PrescriptionService.ItemRequest> items)
            throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.prescribe(consultationId, items);
    }

    @Override
    public Consultation complete(String consultationId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.complete(consultationId);
    }

    @Override
    public Consultation cancel(String consultationId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        requireOwnConsultation(real.get(consultationId));
        return real.cancel(consultationId);
    }

    @Override
    public List<Consultation> getHistory(String patientId) {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        List<Consultation> history = real.getHistory(patientId);
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = access.getUser().getDoctorId();
            if (own == null) throw new exceptions.AccessDeniedException("Doctor account is not linked to a profile.");
            return history.stream().filter(c -> own.equals(c.getDoctorId())).toList();
        }
        return history;
    }

    @Override
    public long countCompletedOn(LocalDate date) {
        access.requireLogin();
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = access.getUser().getDoctorId();
            if (own == null) throw new exceptions.AccessDeniedException("Doctor account is not linked to a profile.");
            return real.countCompletedOn(date, own);
        }
        return real.countCompletedOn(date);
    }

    @Override
    public long countCompletedOn(LocalDate date, String doctorId) {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        if (access.getUser().getRole() == Role.DOCTOR) requireOwnDoctor(doctorId);
        return real.countCompletedOn(date, doctorId);
    }
    private void requireOwnDoctor(String doctorId) {
        if (access.getUser().getRole() == Role.ADMINISTRATOR) return;
        String own = access.getUser().getDoctorId();
        if (own == null || !own.equals(doctorId))
            throw new exceptions.AccessDeniedException("You can only work under your own doctor profile.");
    }

    private void requireOwnConsultation(Consultation consultation) {
        requireOwnDoctor(consultation.getDoctorId());
    }
}
