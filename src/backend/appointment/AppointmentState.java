package backend.appointment;

import java.io.Serializable;

/**
 * State pattern: one class per appointment status.
 * Extends Serializable because the current state object is stored inside Appointment,
 * and Appointment is saved to a file.
 */
public interface AppointmentState extends Serializable {
    void bookAppointment(Appointment appointment);
    void cancelAppointment(Appointment appointment);
    void checkInAppointment(Appointment appointment);
    void completeAppointment(Appointment appointment);
    void inProgressAppointment(Appointment appointment);
    void noShowAppointment(Appointment appointment);
    String getStateName();
    boolean isFinalState();

    /** true while the appointment still uses its time slot (everything except CANCELLED and NO_SHOW). */
    boolean occupiesSlot();
}
