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

    private interface AppointmentStep {
        void run(String appointmentId) throws PersistenceException;
    }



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


    public synchronized QueueEntry callNext(String doctorId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        doctorId = enforceDoctorScope(doctorId);

        for (QueueEntry entry : todayEntriesOf(doctorId)) {
            syncWithAppointment(entry.getAppointmentId());
        }
        List<QueueEntry> today = todayEntriesOf(doctorId);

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

    public synchronized QueueEntry startConsultation(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);

        return updateWithAppointment(
                queueEntryId,
                QueueEntry::startConsultation,
                appointments::startConsultation
        );
    }

    public synchronized QueueEntry completePatient(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);

        return updateWithAppointment(
                queueEntryId,
                QueueEntry::complete,
                appointments::complete
        );
    }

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


    public synchronized QueueEntry markNoResponse(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);
        return update(queueEntryId, QueueEntry::markNoResponse);
    }

    public synchronized QueueEntry requeue(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);

        LocalDateTime now = now();

        return update(queueEntryId, entry -> entry.requeue(now));
    }


    public synchronized QueueEntry skipPatient(String queueEntryId)
            throws PersistenceException {

        access.requireRole(Role.DOCTOR, Role.RECEPTIONIST,
                Role.ADMINISTRATOR);

        return update(queueEntryId, QueueEntry::skip);
    }


    public synchronized QueueEntry changePriority(
            String queueEntryId,
            int newPriority
    ) throws PersistenceException {

        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        QueuePriority level = QueuePriority.fromLevel(newPriority);

        return update(queueEntryId, entry -> entry.setPriority(level.getLevel()));
    }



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



    private QueueEntry update(String queueEntryId, Consumer<QueueEntry> change)
            throws PersistenceException {

        QueueEntry updated = EntityCopier.copyOf(getEntry(queueEntryId));

        change.accept(updated);

        queueRepository.save(updated);
        notifier.announce(updated);

        return updated;
    }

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

    private void restore(QueueEntry original, Exception cause) {
        try {
            queueRepository.save(original);
        } catch (PersistenceException secondary) {
            cause.addSuppressed(secondary);
        }
    }

    private void discard(QueueEntry entry, Exception cause) {
        try {
            queueRepository.delete(entry.getId());
        } catch (PersistenceException secondary) {
            cause.addSuppressed(secondary);
        }
    }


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

    private int nextTokenNumber() {
        return queueRepository.findAll()
                .stream()
                .filter(this::isToday)
                .mapToInt(QueueEntry::getTokenNumber)
                .max()
                .orElse(0) + 1;
    }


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
