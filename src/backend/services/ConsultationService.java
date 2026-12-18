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

/**
 * The RULES of a visit (spec 4.5). The screens never contain these rules; they call this class
 * (through the proxy). It has no Swing code and no file code.
 *
 * It reuses what your friends built instead of repeating it:
 *   PatientService.get / DoctorService.requireActive   -> do the patient and the doctor exist and are active?
 *   Repository<Appointment>                            -> the appointment (the appointment module will plug in here)
 *   ChangeNotifier                                     -> tell the rest of the program something changed
 *   Snapshot                                           -> copy-on-write (see below)
 *
 * FAILURES (spec Scenario 2): it never leaves half-finished data.
 *  - Simple edits: change a COPY of the consultation and save the copy. If a rule fails or the
 *    save fails, the stored consultation is untouched.
 *  - Operations that touch several things (start, prescribe, complete): do the steps in order and,
 *    if a later save fails, undo the earlier ones (rollBack), then report the error.
 */
public class ConsultationService implements ConsultationOperations {

    /** One undo action; it may fail too (that is a PersistenceException as well). */
    private interface Undo { void run() throws PersistenceException; }

    /** One change to apply to a copy of a consultation. */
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

    // ---------------- start ----------------

    /**
     * Opens the consultation of an appointment. If one is already IN_PROGRESS it is returned
     * (the doctor closed the screen and came back). A COMPLETED one cannot be started again.
     *
     * Steps: save the consultation -> add it to the patient's file -> appointment becomes IN_PROGRESS.
     * If a step fails, the earlier ones are undone.
     */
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
                return existing;                                           // resume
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

        consultations.save(created);                                       // step 1
        MedicalRecord recordBefore;
        try {
            recordBefore = records.addVisit(patient.getId(), created.getId());    // step 2
        } catch (PersistenceException e) {
            throw rollBack(e, () -> consultations.delete(created.getId()));
        }
        if (mustMoveAppointment) {                                         // step 3
            try {
                appointment.inProgressAppointment();
                appointments.save(appointment);
            } catch (PersistenceException e) {
                appointment.setState(new StateCheckedIn());                // put the state back in memory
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

    // ---------------- editing the visit ----------------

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

    // ---------------- tests ----------------

    /** The factory decides which kind of test to build; this class never writes "new LabTest". */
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

    /** Allowed even after the visit is completed (results arrive later); the entity decides. */
    @Override
    public synchronized Consultation recordTestResult(String consultationId, String testId, String result)
            throws PersistenceException {
        return change(consultationId, c -> c.recordTestResult(testId, result));
    }

    // ---------------- prescription ----------------

    /**
     * Steps: check the visit is open and has no prescription -> PrescriptionService validates and
     * saves it -> link it to the consultation. If linking fails, the prescription is deleted.
     * From then on only the pharmacy's DispensingFacade changes the prescription.
     */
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

    // ---------------- end of the visit ----------------

    /**
     * A diagnosis is required. Steps: save the consultation as COMPLETED -> appointment becomes
     * COMPLETED. If the appointment cannot be saved, the consultation goes back to IN_PROGRESS.
     * The announced Consultation carries what billing needs (doctor, patient, tests total, prescription).
     */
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
        copy.complete();                                                           // diagnosis + status rules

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

    /** The appointment is left as it is, so the doctor can start a new consultation for it. */
    @Override
    public synchronized Consultation cancel(String consultationId) throws PersistenceException {
        return change(consultationId, Consultation::cancel);
    }

    // ---------------- reading ----------------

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

    // ---------------- helpers ----------------

    private Consultation find(String consultationId) {
        return consultations.findById(consultationId)
                .orElseThrow(() -> new NotFoundException("Consultation not found."));
    }

    /** Copy-on-write: apply the edit to a COPY, save the copy, announce. The original is never half-changed. */
    private Consultation change(String consultationId, Edit edit) throws PersistenceException {
        Consultation copy = Snapshot.of(find(consultationId));
        edit.apply(copy);                  // rules are checked here; nothing is saved yet
        consultations.save(copy);
        notifier.announce(copy);
        return copy;
    }

    /** Runs the undo steps in order. If one fails too, say so clearly instead of hiding it. */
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
