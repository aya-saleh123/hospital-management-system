package backend.appointment;

public class StateCancelled extends AbstractAppointmentState {

    private static final long serialVersionUID = 1L;

    @Override
    public String getStateName() {
        return "CANCELLED";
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
