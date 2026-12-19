package backend.services;

import backend.appointment.Appointment;
import backend.appointment.StateCheckedIn;
import backend.appointment.StateInProgress;
import backend.consultation.Consultation;
import backend.consultation.ConsultationStatus;
import backend.consultation.MedicalRecord;
import backend.consultation.MedicalTest;
import backend.consultation.MedicalTestFactory;
import backend.consultation.Prescription;
import backend.consultation.TestType;
import backend.consultation.VitalSigns;
import backend.hospital.Patient;
import backend.pharmacy.Snapshot;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import filehandling.FileConsultationRepository;
import filehandling.Repository;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;


public class ConsultationService implements ConsultationOperations {


    private interface Undo { void run() throws PersistenceException; }

    private interface Edit { void apply(Consultation copy); }

    private final FileConsultationRepository consultations;
    private final PatientService patients;
    private final DoctorService doctors;
    private final Repository<Appointment> appointments;
    private final MedicalRecordService records;
    private final PrescriptionService prescriptions;
    private final ChangeNotifier notifier;

    public ConsultationService(FileConsultationRepository consultations, PatientService patients,
                               DoctorService doctors, Repository<Appointment> appointments,
                               MedicalRecordService records, PrescriptionService prescriptions,
                               ChangeNotifier notifier) {
        this.consultations = consultations;
        this.patients = patients;
        this.doctors = doctors;
        this.appointments = appointments;
        this.records = records;
        this.prescriptions = prescriptions;
        this.notifier = notifier;
    }


    @Override
    public synchronized Consultation start(String appointmentId, String doctorId) throws PersistenceException {
        Appointment appointment = appointments.findById(appointmentId)
                .orElseThrow(() -> new NotFoundException("Appointment not found."));

        doctors.requireActive(doctorId);
        if (appointment.getDoctorId() != null && !appointment.getDoctorId().equals(doctorId)) {
            throw new InvalidOperationException("This appointment belongs to another doctor.");
        }
        Patient patient = patients.get(appointment.getPatientId());
        if (!patient.isActive()) {
            throw new InvalidOperationException("The patient is inactive.");
        }

        for (Consultation existing : consultations.findByAppointment(appointmentId)) {
            if (existing.getStatus() == ConsultationStatus.IN_PROGRESS) {
                return existing;
            }
            if (existing.getStatus() == ConsultationStatus.COMPLETED) {
                throw new InvalidOperationException("This appointment already has a completed consultation.");
            }
        }

        boolean mustMoveAppointment = appointment.getStatus().equals("CHECKED_IN");
        if (!mustMoveAppointment && !appointment.getStatus().equals("IN_PROGRESS")) {
            throw new InvalidOperationException("The patient must be checked in first (the appointment is "
                    + appointment.getStatus() + ").");
        }

        Consultation created = new Consultation(consultations.generateId(), appointmentId,
                patient.getId(), doctorId);

        consultations.save(created);
        MedicalRecord recordBefore;
        try {
            recordBefore = records.addVisit(patient.getId(), created.getId());
        } catch (PersistenceException e) {
            throw rollBack(e, () -> consultations.delete(created.getId()));
        }
        if (mustMoveAppointment) {
            try {
                appointment.inProgressAppointment();
                appointments.save(appointment);
            } catch (PersistenceException e) {
                appointment.setState(new StateCheckedIn());
                throw rollBack(e,
                        () -> records.undoVisit(patient.getId(), recordBefore),
                        () -> consultations.delete(created.getId()));
            }
        }
        notifier.announce(created);
        return created;
    }

    @Override
    public Consultation get(String consultationId) {
        return find(consultationId);
    }


    @Override
    public synchronized Consultation saveSymptoms(String consultationId, String symptoms)
            throws PersistenceException {
        return change(consultationId, c -> c.recordSymptoms(symptoms));
    }

    @Override
    public synchronized Consultation saveVitals(String consultationId, VitalSigns vitals)
            throws PersistenceException {
        return change(consultationId, c -> c.recordVitals(vitals));
    }

    @Override
    public synchronized Consultation saveDiagnosis(String consultationId, String diagnosis)
            throws PersistenceException {
        return change(consultationId, c -> c.recordDiagnosis(diagnosis));
    }

    @Override
    public synchronized Consultation saveNotes(String consultationId, String notes) throws PersistenceException {
        return change(consultationId, c -> c.recordNotes(notes));
    }

    @Override
    public synchronized MedicalTest requestTest(String consultationId, TestType type, String name)
            throws PersistenceException {
        Consultation copy = Snapshot.of(find(consultationId));
        MedicalTest test = MedicalTestFactory.create(type, copy.nextTestId(), name);
        copy.addTest(test);
        consultations.save(copy);
        notifier.announce(copy);
        return test;
    }

    @Override
    public synchronized Consultation cancelTest(String consultationId, String testId) throws PersistenceException {
        return change(consultationId, c -> c.cancelTest(testId));
    }

    @Override
    public synchronized Consultation recordTestResult(String consultationId, String testId, String result)
            throws PersistenceException {
        return change(consultationId, c -> c.recordTestResult(testId, result));
    }

    @Override
    public synchronized Prescription prescribe(String consultationId, List<PrescriptionService.ItemRequest> items)
            throws PersistenceException {
        Consultation original = find(consultationId);
        if (original.getStatus().isFinished()) {
            throw new InvalidOperationException("This consultation is " + original.getStatus()
                    + ": a prescription cannot be added.");
        }
        if (original.getPrescriptionId() != null) {
            throw new InvalidOperationException("This consultation already has a prescription.");
        }

        Prescription prescription = prescriptions.createFor(original, items);     // validated + saved (PENDING)

        Consultation copy = Snapshot.of(original);
        copy.attachPrescription(prescription.getId());
        try {
            consultations.save(copy);
        } catch (PersistenceException e) {
            throw rollBack(e, () -> prescriptions.discard(prescription.getId()));
        }
        notifier.announce(copy);
        notifier.announce(prescription);                                           // the pharmacy list can refresh
        return prescription;
    }

    @Override
    public synchronized Consultation complete(String consultationId) throws PersistenceException {
        Consultation original = find(consultationId);
        Appointment appointment = appointments.findById(original.getAppointmentId())
                .orElseThrow(() -> new NotFoundException("The appointment of this consultation was not found."));
        if (!appointment.getStatus().equals("IN_PROGRESS")) {
            throw new InvalidOperationException("The appointment is " + appointment.getStatus()
                    + ", so the consultation cannot be completed.");
        }

        Consultation copy = Snapshot.of(original);
        copy.complete();

        consultations.save(copy);
        try {
            appointment.completeAppointment();
            appointments.save(appointment);
        } catch (PersistenceException e) {
            appointment.setState(new StateInProgress());
            throw rollBack(e, () -> consultations.save(original));
        }
        notifier.announce(copy);
        return copy;
    }


    @Override
    public synchronized Consultation cancel(String consultationId) throws PersistenceException {
        return change(consultationId, Consultation::cancel);
    }


    @Override
    public List<Consultation> getHistory(String patientId) {
        patients.get(patientId);                                                   // NotFoundException if unknown
        return consultations.findByPatient(patientId).stream()
                .sorted(Comparator.comparing(Consultation::getCreatedAt).reversed())
                .toList();
    }

    @Override
    public long countCompletedOn(LocalDate date) {
        return consultations.findByStatus(ConsultationStatus.COMPLETED).stream()
                .filter(c -> c.getCompletedAt() != null && c.getCompletedAt().toLocalDate().equals(date))
                .count();
    }

    @Override
    public long countCompletedOn(LocalDate date, String doctorId) {
        return consultations.findByStatus(ConsultationStatus.COMPLETED).stream()
                .filter(c -> doctorId.equals(c.getDoctorId()))
                .filter(c -> c.getCompletedAt() != null && c.getCompletedAt().toLocalDate().equals(date))
                .count();
    }


    private Consultation find(String consultationId) {
        return consultations.findById(consultationId)
                .orElseThrow(() -> new NotFoundException("Consultation not found."));
    }

    private Consultation change(String consultationId, Edit edit) throws PersistenceException {
        Consultation copy = Snapshot.of(find(consultationId));
        edit.apply(copy);
        consultations.save(copy);
        notifier.announce(copy);
        return copy;
    }


    private PersistenceException rollBack(PersistenceException failure, Undo... steps) {
        for (Undo step : steps) {
            try {
                step.run();
            } catch (PersistenceException undoFailure) {
                PersistenceException worse = new PersistenceException(
                        "The operation failed and could not be fully undone - check the data: "
                                + failure.getMessage(), undoFailure);
                worse.addSuppressed(failure);
                return worse;
            }
        }
        return failure;
    }
}
