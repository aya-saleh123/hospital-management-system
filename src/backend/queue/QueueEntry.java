package backend.queue;

import backend.hospital.Entity;
import exceptions.InvalidOperationException;
import exceptions.ValidationException;

import java.time.Duration;
import java.time.LocalDateTime;

public class QueueEntry extends Entity {

    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "QUE";

    /** After this many unanswered calls a patient can no longer be put back in the queue. */
    public static final int MAX_MISSED_CALLS = 2;

    private final String appointmentId;
    private final String patientId;
    private final String doctorId;
    private final int tokenNumber;
    private final LocalDateTime checkInTime;

    private int priority;
    private QueueStatus status;
    private LocalDateTime queuedAt;     // when the patient (re)joined the waiting line
    private LocalDateTime calledAt;     // when the patient was last called, null if not called
    private int missedCalls;

    public QueueEntry(
            String id,
            String appointmentId,
            String patientId,
            String doctorId,
            int tokenNumber,
            int priority
    ) {
        this(id, appointmentId, patientId, doctorId, tokenNumber, priority, LocalDateTime.now());
    }

    public QueueEntry(
            String id,
            String appointmentId,
            String patientId,
            String doctorId,
            int tokenNumber,
            int priority,
            LocalDateTime checkInTime
    ) {
        super(id);

        if (appointmentId == null || appointmentId.isBlank()
                || patientId == null || patientId.isBlank()
                || doctorId == null || doctorId.isBlank()
                || checkInTime == null) {
            throw new ValidationException("Queue entry information is incomplete.");
        }

        if (tokenNumber <= 0) {
            throw new ValidationException("Token number must be positive.");
        }

        QueuePriority.fromLevel(priority);   // throws if the priority is not 0, 1 or 2

        this.appointmentId = appointmentId;
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.tokenNumber = tokenNumber;
        this.priority = priority;
        this.checkInTime = checkInTime;
        this.queuedAt = checkInTime;
        this.status = QueueStatus.WAITING;
    }

    public String getAppointmentId() {
        return appointmentId;
    }

    public String getPatientId() {
        return patientId;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public int getTokenNumber() {
        return tokenNumber;
    }

    /** Text shown to the patient, e.g. A-014. */
    public String getTokenLabel() {
        return String.format("A-%03d", tokenNumber);
    }

    public int getPriority() {
        return priority;
    }

    public String getPriorityLabel() {
        return QueuePriority.fromLevel(priority).getLabel();
    }

    public LocalDateTime getCheckInTime() {
        return checkInTime;
    }

    public LocalDateTime getQueuedAt() {
        return queuedAt;
    }

    public LocalDateTime getCalledAt() {
        return calledAt;
    }

    public int getMissedCalls() {
        return missedCalls;
    }

    public QueueStatus getStatus() {
        return status;
    }

    /** Minutes the patient waited (still waiting: until now, called: until the call, otherwise 0). */
    public long getWaitMinutes(LocalDateTime now) {
        if (status == QueueStatus.WAITING) {
            return Math.max(0, Duration.between(checkInTime, now).toMinutes());
        }
        if (calledAt != null) {
            return Math.max(0, Duration.between(checkInTime, calledAt).toMinutes());
        }
        return 0;
    }

    public void setPriority(int priority) {
        QueuePriority.fromLevel(priority);

        if (status != QueueStatus.WAITING) {
            throw new InvalidOperationException(
                    "Priority can only be changed while waiting."
            );
        }

        this.priority = priority;
    }

    public void call() {
        call(LocalDateTime.now());
    }

    public void call(LocalDateTime now) {
        if (status != QueueStatus.WAITING) {
            throw new InvalidOperationException(
                    "Only waiting patients can be called."
            );
        }

        status = QueueStatus.CALLED;
        calledAt = now;
    }

    public void startConsultation() {
        if (status != QueueStatus.CALLED) {
            throw new InvalidOperationException(
                    "Only a called patient can start the consultation."
            );
        }

        status = QueueStatus.IN_CONSULTATION;
    }

    public void complete() {
        if (status != QueueStatus.IN_CONSULTATION) {
            throw new InvalidOperationException(
                    "Only a patient in consultation can be completed."
            );
        }

        status = QueueStatus.COMPLETED;
    }

    public void markNoResponse() {
        if (status != QueueStatus.CALLED) {
            throw new InvalidOperationException(
                    "Only a called patient can be marked as no response."
            );
        }

        status = QueueStatus.NO_RESPONSE;
        missedCalls++;
    }

    /** A patient who did not answer goes back to the END of their priority group. */
    public void requeue(LocalDateTime now) {
        if (status != QueueStatus.NO_RESPONSE) {
            throw new InvalidOperationException(
                    "Only a patient who did not respond can be put back in the queue."
            );
        }

        if (missedCalls >= MAX_MISSED_CALLS) {
            throw new InvalidOperationException(
                    "The patient missed " + missedCalls + " calls and cannot be put back in the queue."
            );
        }

        status = QueueStatus.WAITING;
        queuedAt = now;
        calledAt = null;
    }

    public void skip() {
        if (status != QueueStatus.WAITING
                && status != QueueStatus.CALLED
                && status != QueueStatus.NO_RESPONSE) {
            throw new InvalidOperationException(
                    "This queue entry cannot be skipped."
            );
        }

        status = QueueStatus.SKIPPED;
    }
}
