package backend.appointment;

public class StateCheckedIn extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "CHECKED_IN";
    }

    @Override
    public void inProgressAppointment(Appointment appointment) {
        appointment.setState(new StateInProgress());
    }
}