package backend.appointment;

import java.time.LocalDateTime;


public record TimeSlot(LocalDateTime start, LocalDateTime end, Appointment appointment) {

    public boolean isOccupied() {
        return appointment != null;
    }
}
