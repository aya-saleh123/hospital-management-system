package backend.appointment;

public class StateInProgress extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "IN_PROGRESS";
    }

    @Override
    public void completeAppointment(Appointment appointment) {
        appointment.setState(new StateCompleted());
    }
}