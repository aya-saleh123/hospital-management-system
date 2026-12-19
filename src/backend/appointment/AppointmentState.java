package backend.appointment;

import java.io.Serializable;

public interface AppointmentState extends Serializable {
    void bookAppointment(Appointment appointment);
    void cancelAppointment(Appointment appointment);
    void checkInAppointment(Appointment appointment);
    void completeAppointment(Appointment appointment);
    void inProgressAppointment(Appointment appointment);
    void noShowAppointment(Appointment appointment);
    String getStateName();
    boolean isFinalState();
    boolean occupiesSlot();
}
