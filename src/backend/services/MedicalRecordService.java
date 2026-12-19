package backend.services;

import backend.consultation.Consultation;
import backend.consultation.MedicalRecord;
import backend.consultation.Prescription;
import backend.hospital.Role;
import backend.pharmacy.Snapshot;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import filehandling.FileConsultationRepository;
import filehandling.FileMedicalRecordRepository;
import filehandling.FilePrescriptionRepository;

import java.util.Comparator;
import java.util.List;

public class MedicalRecordService {


    public record History(MedicalRecord record, List<Consultation> consultations,
                          List<Prescription> prescriptions) { }

    private final FileMedicalRecordRepository records;
    private final FileConsultationRepository consultations;
    private final FilePrescriptionRepository prescriptions;
    private final PatientService patients;
    private final Access access;
    private final ChangeNotifier notifier;

    public MedicalRecordService(FileMedicalRecordRepository records, FileConsultationRepository consultations,
                                FilePrescriptionRepository prescriptions, PatientService patients,
                                Access access, ChangeNotifier notifier) {
        this.records = records;
        this.consultations = consultations;
        this.prescriptions = prescriptions;
        this.patients = patients;
        this.access = access;
        this.notifier = notifier;
    }

    public MedicalRecord getRecord(String patientId) {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        patients.get(patientId);                                  // NotFoundException if no such patient
        return records.findByPatient(patientId).orElseGet(() -> new MedicalRecord(patientId));
    }

    public History getHistory(String patientId) {
        MedicalRecord record = getRecord(patientId);              // role check + patient check
        List<Consultation> visits = consultations.findByPatient(patientId).stream()
                .sorted(Comparator.comparing(Consultation::getCreatedAt).reversed())
                .toList();
        List<Prescription> orders = prescriptions.findByPatient(patientId).stream()
                .sorted(Comparator.comparing(Prescription::getCreatedAt).reversed())
                .toList();
        return new History(record, visits, orders);
    }


    public synchronized MedicalRecord addAllergy(String patientId, String allergy) throws PersistenceException {
        access.requireRole(Role.DOCTOR);
        patients.get(patientId);
        MedicalRecord copy = copyOrNew(patientId);
        copy.addAllergy(allergy);
        records.save(copy);
        notifier.announce(copy);
        return copy;
    }

    public synchronized MedicalRecord removeAllergy(String patientId, String allergy) throws PersistenceException {
        access.requireRole(Role.DOCTOR);
        patients.get(patientId);
        MedicalRecord copy = copyOrNew(patientId);
        if (!copy.removeAllergy(allergy)) {
            throw new NotFoundException("This allergy is not in the patient's file.");
        }
        records.save(copy);
        notifier.announce(copy);
        return copy;
    }

    synchronized MedicalRecord addVisit(String patientId, String consultationId) throws PersistenceException {
        MedicalRecord before = records.findByPatient(patientId).orElse(null);
        MedicalRecord after = (before == null) ? new MedicalRecord(patientId) : Snapshot.of(before);
        after.addConsultation(consultationId);
        records.save(after);
        return before;
    }

    synchronized void undoVisit(String patientId, MedicalRecord before) throws PersistenceException {
        if (before == null) {
            records.delete(MedicalRecord.idFor(patientId));
        } else {
            records.save(before);
        }
    }

    private MedicalRecord copyOrNew(String patientId) throws PersistenceException {
        MedicalRecord existing = records.findByPatient(patientId).orElse(null);
        return (existing == null) ? new MedicalRecord(patientId) : Snapshot.of(existing);
    }
}
