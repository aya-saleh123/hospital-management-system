package backend.appointment;

public class StateNoShow extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "NO_SHOW";
    }

    @Override
    public boolean isFinalState() {
        return true;
    }

    @Override
    public boolean occupiesSlot() {
        return false;
    }
}
