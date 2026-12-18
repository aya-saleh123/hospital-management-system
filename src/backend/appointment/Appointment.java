package backend.appointment;

import backend.hospital.Entity;
import exceptions.InvalidOperationException;
import exceptions.ValidationException;

import java.time.LocalDateTime;
import java.util.Objects;

import static backend.hospital.Validations.validateMinutes;

public class Appointment extends Entity {
    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "APT";

    private final String patientId;
    private final String doctorId;
    private final String departmentId;
    private final int durationMinutes;

    private LocalDateTime dateTime;
    private String reason;

    private AppointmentState state;
    private boolean walkIn;

    public Appointment(String id, String patientId, String doctorId, String departmentId,
                       LocalDateTime dateTime, int durationMinutes, String reason) {
        this(id, patientId, doctorId, departmentId, dateTime, durationMinutes, reason, LocalDateTime.now());
    }

    /** A normal booking: the time must be after "now" (given by the service, so tests can control it). */
    public Appointment(String id, String patientId, String doctorId, String departmentId,
                       LocalDateTime dateTime, int durationMinutes, String reason, LocalDateTime now) {
        this(id, patientId, doctorId, departmentId, dateTime, durationMinutes, reason, now, false);
    }

    /** A patient who arrived without a booking: the slot may already have started, but must not be over. */
    public static Appointment walkIn(String id, String patientId, String doctorId, String departmentId,
                                     LocalDateTime dateTime, int durationMinutes, String reason,
                                     LocalDateTime now) {
        return new Appointment(id, patientId, doctorId, departmentId, dateTime, durationMinutes, reason, now, true);
    }

    private Appointment(String id, String patientId, String doctorId, String departmentId,
                        LocalDateTime dateTime, int durationMinutes, String reason,
                        LocalDateTime now, boolean walkIn) {
        super(id);
        if (patientId == null || patientId.isBlank()) {
            throw new ValidationException("Patient ID is required.");
        }
        if ((doctorId == null || doctorId.isBlank()) && (departmentId == null || departmentId.isBlank())) {
            throw new ValidationException("An appointment must have a doctor or department.");
        }
        if (dateTime == null) {
            throw new ValidationException("Appointment date is required.");
        }
        LocalDateTime mustBeInFuture = walkIn ? dateTime.plusMinutes(durationMinutes) : dateTime;
        if (!mustBeInFuture.isAfter(now)) {
            throw new ValidationException("Appointment date must be in the future.");
        }
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("Appointment reason is required.");
        }

        this.patientId = patientId.trim();
        this.doctorId = doctorId == null || doctorId.isBlank() ? null : doctorId.trim();
        this.departmentId = departmentId == null || departmentId.isBlank() ? null : departmentId.trim();
        this.dateTime = dateTime;
        this.durationMinutes = validateMinutes(durationMinutes);
        this.reason = reason.trim();
        this.state = new StateBooked();
        this.walkIn = walkIn;
    }

    public boolean isWalkIn() {
        return walkIn;
    }

    public String getPatientId() {
        return patientId;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public String getDepartmentId() {
        return departmentId;
    }

    public LocalDateTime getDateTime() {
        return dateTime;
    }

    public int getDurationMinutes() {
        return durationMinutes;
    }

    public LocalDateTime getEndDateTime() {
        return dateTime.plusMinutes(durationMinutes);
    }

    public String getReason() {
        return reason;
    }

    public AppointmentState getState() {
        return state;
    }

    // Status is derived from the current state object.
    public String getStatus() {
        return state.getStateName();
    }

    public void setState(AppointmentState state) {
        this.state = Objects.requireNonNull(state);
    }

    /** true if this appointment still uses its time slot (not cancelled / no-show). */
    public boolean occupiesSlot() {
        return state.occupiesSlot();
    }

    /** true if this appointment's time range overlaps [start, end). */
    public boolean overlaps(LocalDateTime start, LocalDateTime end) {
        return dateTime.isBefore(end) && start.isBefore(getEndDateTime());
    }

    // State transitions

    public void bookAppointment() {
        state.bookAppointment(this);
    }

    public void cancelAppointment() {
        state.cancelAppointment(this);
    }

    public void checkInAppointment() {
        state.checkInAppointment(this);
    }

    public void inProgressAppointment() {
        state.inProgressAppointment(this);
    }

    public void completeAppointment() {
        state.completeAppointment(this);
    }

    public void noShowAppointment() {
        state.noShowAppointment(this);
    }

    public void reschedule(LocalDateTime newDateTime) {
        reschedule(newDateTime, LocalDateTime.now());
    }

    public void reschedule(LocalDateTime newDateTime, LocalDateTime now) {
        if (state.isFinalState()) {
            throw new InvalidOperationException("A completed, cancelled, or no-show appointment cannot be rescheduled.");
        }

        if (newDateTime == null || !newDateTime.isAfter(now)) {
            throw new ValidationException("New appointment date must be in the future.");
        }

        this.dateTime = newDateTime;
    }

    public void setReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("Appointment reason is required.");
        }
        this.reason = reason.trim();
    }
}
