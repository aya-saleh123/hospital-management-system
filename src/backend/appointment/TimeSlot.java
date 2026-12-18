package backend.appointment;

import java.time.LocalDateTime;

/**
 * One slot of a doctor's day, used by the schedule views.
 * 'appointment' is the appointment occupying the slot, or null when the slot is free.
 */
public record TimeSlot(LocalDateTime start, LocalDateTime end, Appointment appointment) {

    public boolean isOccupied() {
        return appointment != null;
    }
}
