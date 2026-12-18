package backend.appointment;

import backend.hospital.Entity;
import exceptions.ValidationException;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class WorkingSchedule extends Entity {

    private static final long serialVersionUID = 1L;

    public static final String ID_PREFIX = "SCH";

    private final String doctorId;
    private final DayOfWeek day;

    private LocalTime startTime;
    private LocalTime endTime;
    private boolean active;

    public WorkingSchedule(
            String id,
            String doctorId,
            DayOfWeek day,
            LocalTime startTime,
            LocalTime endTime
    ) {
        super(id);

        if (doctorId == null || doctorId.isBlank()
                || day == null || startTime == null || endTime == null
                || !endTime.isAfter(startTime)) {
            throw new ValidationException(startTime != null && endTime != null
                    ? "The end time must be after the start time." : "Day, start time and end time are required.");
        }

        this.doctorId = doctorId;
        this.day = day;
        this.startTime = startTime;
        this.endTime = endTime;
        this.active = true;
    }

    public String getDoctorId() {
        return doctorId;
    }

    public DayOfWeek getDay() {
        return day;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public boolean isActive() {
        return active;
    }

    public void updateHours(LocalTime start, LocalTime end) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new ValidationException("The end time must be after the start time.");
        }

        startTime = start;
        endTime = end;
    }

    public void activate() {
        active = true;
    }

    public void deactivate() {
        active = false;
    }

    /** true if both windows are on the same day and share some time (touching ends do not overlap). */
    public boolean overlaps(WorkingSchedule other) {
        return day == other.day && startTime.isBefore(other.endTime) && other.startTime.isBefore(endTime);
    }

    /** true if an appointment starting at 'time' and lasting durationMinutes fits inside the working hours. */
    public boolean contains(LocalTime time, int durationMinutes) {
        if (!active || time == null || durationMinutes <= 0) {
            return false;
        }

        long endSecond = time.toSecondOfDay() + durationMinutes * 60L;

        return !time.isBefore(startTime) && endSecond <= endTime.toSecondOfDay();
    }

    /** Start times of all slots of this length, e.g. 09:00, 09:30, 10:00 ... Empty if inactive. */
    public List<LocalTime> slotStarts(int durationMinutes) {
        List<LocalTime> starts = new ArrayList<>();

        if (!active || durationMinutes <= 0) {
            return starts;
        }

        long step = durationMinutes * 60L;

        for (long second = startTime.toSecondOfDay();
             second + step <= endTime.toSecondOfDay();
             second += step) {
            starts.add(LocalTime.ofSecondOfDay(second));
        }

        return starts;
    }

    /** true if 'time' is exactly the start of one of the slots. */
    public boolean isSlotStart(LocalTime time, int durationMinutes) {
        return time != null && slotStarts(durationMinutes).contains(time);
    }
}
