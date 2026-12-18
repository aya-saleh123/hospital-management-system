package backend.appointment;

public class StateCompleted extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "COMPLETED";
    }

    @Override
    public boolean isFinalState() {
        return true;
    }
}