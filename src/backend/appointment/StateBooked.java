package backend.appointment;

public class StateBooked extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "BOOKED";
    }

    @Override
    public void cancelAppointment(Appointment appointment) {
        appointment.setState(new StateCancelled());
    }

    @Override
    public void checkInAppointment(Appointment appointment) {
        appointment.setState(new StateCheckedIn());
    }

    @Override
    public void noShowAppointment(Appointment appointment) {
        appointment.setState(new StateNoShow());
    }
}