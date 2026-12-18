package backend.appointment;

import exceptions.InvalidOperationException;

public abstract class AbstractAppointmentState implements AppointmentState {
    private static final long serialVersionUID = 1L;

    protected void invalidTransition(String message) {
        throw new InvalidOperationException(message);
    }

    @Override
    public void bookAppointment(Appointment appointment) {
        invalidTransition("Appointment is already booked.");
    }

    @Override
    public void cancelAppointment(Appointment appointment) {
        invalidTransition("Appointment cannot be cancelled in its current state.");
    }

    @Override
    public void checkInAppointment(Appointment appointment) {
        invalidTransition("Appointment cannot be checked in in its current state.");
    }

    @Override
    public void inProgressAppointment(Appointment appointment) {
        invalidTransition("Consultation cannot start in the current state.");
    }

    @Override
    public void completeAppointment(Appointment appointment) {
        invalidTransition("Appointment cannot be completed in its current state.");
    }

    @Override
    public void noShowAppointment(Appointment appointment) {
        invalidTransition("Appointment cannot be marked as no-show in its current state.");
    }

    @Override
    public boolean isFinalState() {
        return false;
    }

    @Override
    public boolean occupiesSlot() {
        return true;
    }
}