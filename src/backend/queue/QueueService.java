package backend.queue;

import backend.appointment.Appointment;
import backend.appointment.AppointmentService;
import backend.hospital.Role;
import backend.services.Access;
import backend.services.ChangeNotifier;
import backend.services.EntityCopier;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileQueueRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Today's patient queue.
 *
 * Rules:
 *  - a patient joins the queue by being checked in (the appointment becomes CHECKED_IN)
 *  - tokens are numbered 1, 2, 3 ... for the whole hospital and start again every day
 *  - the next patient is the one with the highest priority; same priority = first come, first served
 *  - a doctor serves one patient at a time
 *  - a patient who does not answer can be put back (up to QueueEntry.MAX_MISSED_CALLS calls) or skipped
 *
 * Every change is made on a COPY of the entry (see EntityCopier). When a change also needs the
 * appointment to change, the queue is saved first and, if the appointment step fails, the queue
 * is put back, so the two never disagree.
 */
public class QueueService {

    private final FileQueueRepository queueRepository;
    private final AppointmentService appointments;
    private final Access access;
    private final ChangeNotifier notifier;
    private final Clock clock;

    public QueueService(
            FileQueueRepository queueRepository,
            AppointmentService appointments,
            Access access,
            ChangeNotifier notifier
    ) {
        this(queueRepository, appointments, access, notifier, Clock.systemDefaultZone());
    }

    /** The clock can be replaced so tests can control "now". */
    public QueueService(
            FileQueueRepository queueRepository,
            AppointmentService appointments,
            Access access,
            ChangeNotifier notifier,
            Clock clock
    ) {
        this.queueRepository = queueRepository;
        this.appointments = appointments;
        this.access = access;
        this.notifier = notifier;
        this.clock = clock;
    }

    /** A step on the appointment that happens after the queue entry was saved. */
    private interface AppointmentStep {
        void run(String appointmentId) throws PersistenceException;
    }

    // PATIENT CHECK-IN AND QUEUE REGISTRATION

    public synchronized QueueEntry checkIn(
            String appointmentId,
            int priority
    ) throws PersistenceException {

        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        QueuePriority level = QueuePriority.fromLevel(priority);

        if (!queueRepository.findByAppointment(appointmentId).isEmpty()) {
            throw new InvalidOperationException(
                    "This appointment is already registered in the queue."
            );
        }

        // Must be BOOKED and scheduled for today, otherwise NotFound / InvalidOperation is thrown here.
        Appointment appointment = appointments.requireCanCheckIn(appointmentId);

        QueueEntry entry = new QueueEntry(
                queueRepository.generateId(),
                appointment.getId(),
                appointment.getPatientId(),
                appointment.getDoctorId(),
                nextTokenNumber(),
                level.getLevel(),
                now()
        );

        queueRepository.save(entry);

        try {
            appointments.checkIn(appointment.getId());
        } catch (PersistenceException | RuntimeException e) {
            discard(entry, e);
            throw e;
        }

        notifier.announce(entry);

        return entry;
    }

    // CALL NEXT PATIENT

    public synchronized QueueEntry callNext(String doctorId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        doctorId = enforceDoctorScope(doctorId);

        // A visit that already ended must not keep blocking the queue.
        for (QueueEntry entry : todayEntriesOf(doctorId)) {
            syncWithAppointment(entry.getAppointmentId());
        }
        List<QueueEntry> today = todayEntriesOf(doctorId);

        // A doctor serves one patient at a time.
        boolean busy = today.stream().anyMatch(q ->
                q.getStatus() == QueueStatus.CALLED || q.getStatus() == QueueStatus.IN_CONSULTATION);

        if (busy) {
            throw new InvalidOperationException(
                    "Finish the patient who is currently called or in consultation first."
            );
        }

        QueueEntry next = today.stream()
                .filter(q -> q.getStatus() == QueueStatus.WAITING)
                .min(queueOrder())
                .orElseThrow(() ->
                        new NotFoundException("No patients are waiting."));

        LocalDateTime now = now();

        return update(next.getId(), entry -> entry.call(now));
    }

    // CONSULTATION

    /** CALLED -> IN_CONSULTATION, and the appointment becomes IN_PROGRESS. */
    public synchronized QueueEntry startConsultation(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);

        return updateWithAppointment(
                queueEntryId,
                QueueEntry::startConsultation,
                appointments::startConsultation
        );
    }

    /** IN_CONSULTATION -> COMPLETED, and the appointment becomes COMPLETED. */
    public synchronized QueueEntry completePatient(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);

        return updateWithAppointment(
                queueEntryId,
                QueueEntry::complete,
                appointments::complete
        );
    }

    /**
     * Moves the queue entry to match its appointment after the consultation module changed it:
     * appointment IN_PROGRESS -> IN_CONSULTATION, appointment COMPLETED -> COMPLETED.
     * Does nothing when the entry already matches, so it is safe to call again after a failure.
     */
    public synchronized void syncWithAppointment(String appointmentId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);

        QueueEntry entry = findByAppointment(appointmentId).orElse(null);
        if (entry == null) return;

        String appointmentStatus = appointments.get(appointmentId).getStatus();
        boolean finished = appointmentStatus.equals("COMPLETED");
        boolean begin = entry.getStatus() == QueueStatus.CALLED
                && (finished || appointmentStatus.equals("IN_PROGRESS"));
        boolean end = finished && (begin || entry.getStatus() == QueueStatus.IN_CONSULTATION);

        if (begin || end) {
            update(entry.getId(), e -> {
                if (begin) e.startConsultation();
                if (end) e.complete();
            });
        }
    }

    // PATIENT DID NOT RESPOND

    public synchronized QueueEntry markNoResponse(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);

        // The appointment stays CHECKED_IN; it is not automatically a no-show.
        return update(queueEntryId, QueueEntry::markNoResponse);
    }

    /** Puts a patient who did not respond back at the end of their priority group. */
    public synchronized QueueEntry requeue(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);

        LocalDateTime now = now();

        return update(queueEntryId, entry -> entry.requeue(now));
    }

    // SKIP A PATIENT

    public synchronized QueueEntry skipPatient(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);

        return update(queueEntryId, QueueEntry::skip);
    }

    // CHANGE PRIORITY

    public synchronized QueueEntry changePriority(
            String queueEntryId,
            int newPriority
    ) throws PersistenceException {

        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        QueuePriority level = QueuePriority.fromLevel(newPriority);

        return update(queueEntryId, entry -> entry.setPriority(level.getLevel()));
    }

    // VIEW QUEUE (today only)

    /** Everyone who checked in today, in token order. */
    public List<QueueEntry> getTodayQueue() {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        String ownDoctorId = access.getUser().getRole() == Role.DOCTOR ? enforceDoctorScope(null) : null;
        return queueRepository.findAll()
                .stream()
                .filter(this::isToday)
                .filter(q -> ownDoctorId == null || ownDoctorId.equals(q.getDoctorId()))
                .sorted(Comparator.comparingInt(QueueEntry::getTokenNumber))
                .toList();
    }

    /** Today's entries of one doctor (all statuses), in token order. */
    public List<QueueEntry> getDoctorQueue(String doctorId) {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = access.getUser().getDoctorId();
            if (own == null || (doctorId != null && !doctorId.equals(own)))
                throw new exceptions.AccessDeniedException("You can only access your own queue.");
            doctorId = own;
        }
        return todayEntriesOf(doctorId)
                .stream()
                .sorted(Comparator.comparingInt(QueueEntry::getTokenNumber))
                .toList();
    }

    /** Patients still waiting for this doctor, in the order they will be called. */
    public List<QueueEntry> getWaitingPatients(String doctorId) {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = access.getUser().getDoctorId();
            if (own == null || (doctorId != null && !doctorId.equals(own)))
                throw new exceptions.AccessDeniedException("You can only access your own queue.");
            doctorId = own;
        }
        return todayEntriesOf(doctorId)
                .stream()
                .filter(q -> q.getStatus() == QueueStatus.WAITING)
                .sorted(queueOrder())
                .toList();
    }

    /** 1 = will be called next. Only for waiting patients. */
    public int getPosition(String queueEntryId) {
        QueueEntry entry = getEntry(queueEntryId);

        if (entry.getStatus() != QueueStatus.WAITING) {
            throw new InvalidOperationException("Only waiting patients have a position in the queue.");
        }

        List<QueueEntry> waiting = getWaitingPatients(entry.getDoctorId());

        for (int i = 0; i < waiting.size(); i++) {
            if (waiting.get(i).getId().equals(entry.getId())) {
                return i + 1;
            }
        }
        throw new NotFoundException("Queue entry is not in today's queue.");
    }

    /** Card numbers for one doctor, or for the whole hospital when doctorId is null. */
    public QueueSummary getSummary(String doctorId) {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        if (access.getUser().getRole() == Role.DOCTOR) doctorId = enforceDoctorScope(doctorId);
        List<QueueEntry> entries = doctorId == null
                ? getTodayQueue()
                : todayEntriesOf(doctorId);

        long waiting = entries.stream().filter(q -> q.getStatus() == QueueStatus.WAITING).count();
        long called = entries.stream().filter(q -> q.getStatus() == QueueStatus.CALLED).count();
        long inConsultation = entries.stream().filter(q -> q.getStatus() == QueueStatus.IN_CONSULTATION).count();
        long completed = entries.stream().filter(q -> q.getStatus() == QueueStatus.COMPLETED).count();

        // Average wait of everyone who has already been called today.
        double averageSeconds = entries.stream()
                .filter(q -> q.getCalledAt() != null)
                .mapToLong(q -> Duration.between(q.getCheckInTime(), q.getCalledAt()).toSeconds())
                .average()
                .orElse(0);

        return new QueueSummary(
                (int) waiting,
                (int) called,
                (int) inConsultation,
                (int) completed,
                (int) Math.round(Math.max(0, averageSeconds) / 60.0)
        );
    }

    public QueueEntry getEntry(String id) {
        access.requireLogin();
        QueueEntry entry = queueRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Queue entry not found."));
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = enforceDoctorScope(null);
            if (!own.equals(entry.getDoctorId()))
                throw new exceptions.AccessDeniedException("You can only access your own queue entries.");
        }
        return entry;
    }

    public Optional<QueueEntry> findByAppointment(String appointmentId) {
        access.requireLogin();
        return queueRepository.findByAppointment(appointmentId).stream()
                .filter(entry -> access.getUser().getRole() != Role.DOCTOR
                        || (access.getUser().getDoctorId() != null
                        && access.getUser().getDoctorId().equals(entry.getDoctorId())))
                .findFirst();
    }

    // INTERNAL HELPERS

    /** Copy -> change -> save -> announce. If anything fails, the stored entry stays untouched. */
    private QueueEntry update(String queueEntryId, Consumer<QueueEntry> change)
            throws PersistenceException {

        QueueEntry updated = EntityCopier.copyOf(getEntry(queueEntryId));

        change.accept(updated);

        queueRepository.save(updated);
        notifier.announce(updated);

        return updated;
    }

    /** Same as update, but the appointment is changed too; if that fails the queue entry is put back. */
    private QueueEntry updateWithAppointment(
            String queueEntryId,
            Consumer<QueueEntry> change,
            AppointmentStep appointmentStep
    ) throws PersistenceException {

        QueueEntry original = getEntry(queueEntryId);
        QueueEntry updated = EntityCopier.copyOf(original);

        change.accept(updated);

        queueRepository.save(updated);

        try {
            appointmentStep.run(updated.getAppointmentId());
        } catch (PersistenceException | RuntimeException e) {
            restore(original, e);
            throw e;
        }

        notifier.announce(updated);

        return updated;
    }

    /** Undo: put the untouched original back. A failure here is attached to the real cause. */
    private void restore(QueueEntry original, Exception cause) {
        try {
            queueRepository.save(original);
        } catch (PersistenceException secondary) {
            cause.addSuppressed(secondary);
        }
    }

    /** Undo: remove an entry that was saved but whose appointment step failed. */
    private void discard(QueueEntry entry, Exception cause) {
        try {
            queueRepository.delete(entry.getId());
        } catch (PersistenceException secondary) {
            cause.addSuppressed(secondary);
        }
    }

    /** A doctor is limited to their own queue; an administrator must say which doctor is meant. */
    private String enforceDoctorScope(String requestedDoctorId) {
        if (access.getUser().getRole() == Role.ADMINISTRATOR) {
            if (requestedDoctorId == null) throw new ValidationException("Choose a doctor.");
            return requestedDoctorId;
        }
        String own = access.getUser().getDoctorId();
        if (own == null || (requestedDoctorId != null && !own.equals(requestedDoctorId)))
            throw new exceptions.AccessDeniedException("You can only access your own doctor queue.");
        return own;
    }

    private List<QueueEntry> todayEntriesOf(String doctorId) {
        return queueRepository.findByDoctor(doctorId)
                .stream()
                .filter(this::isToday)
                .toList();
    }

    private boolean isToday(QueueEntry entry) {
        return entry.getCheckInTime().toLocalDate().equals(today());
    }

    /** Next token of the day: 1 for the first patient, then 2, 3 ... */
    private int nextTokenNumber() {
        return queueRepository.findAll()
                .stream()
                .filter(this::isToday)
                .mapToInt(QueueEntry::getTokenNumber)
                .max()
                .orElse(0) + 1;
    }

    /** Call order: highest priority first, then who joined the line first, then lowest token. */
    private Comparator<QueueEntry> queueOrder() {
        return Comparator
                .comparingInt(QueueEntry::getPriority)
                .reversed()
                .thenComparing(QueueEntry::getQueuedAt)
                .thenComparingInt(QueueEntry::getTokenNumber);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
