package backend.appointment;

import backend.hospital.Doctor;
import backend.hospital.Role;
import backend.services.Access;
import backend.services.ChangeNotifier;
import backend.services.DoctorService;
import backend.services.EntityCopier;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileAppointmentRepository;
import filehandling.FileScheduleRepository;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Working hours of doctors. A doctor can have several ACTIVE windows on one day (for example a
 * morning clinic 09:00-13:00 and an evening clinic 17:00-21:00) as long as they do not overlap.
 * Hours cannot be changed in a way that leaves an already booked appointment outside of them.
 */
public class ScheduleService {

    private final FileScheduleRepository repo;
    private final DoctorService doctors;
    private final FileAppointmentRepository appointments;
    private final Access access;
    private final ChangeNotifier notifier;
    private final Clock clock;

    public ScheduleService(FileScheduleRepository repo, DoctorService doctors,
                           FileAppointmentRepository appointments, Access access, ChangeNotifier notifier) {
        this(repo, doctors, appointments, access, notifier, Clock.systemDefaultZone());
    }

    /** The clock can be replaced so tests can control "now". */
    public ScheduleService(FileScheduleRepository repo, DoctorService doctors,
                           FileAppointmentRepository appointments, Access access, ChangeNotifier notifier,
                           Clock clock) {
        this.repo = repo;
        this.doctors = doctors;
        this.appointments = appointments;
        this.access = access;
        this.notifier = notifier;
        this.clock = clock;
    }

    public synchronized WorkingSchedule addSchedule(String doctorId, DayOfWeek day,
                                                    LocalTime start, LocalTime end)
            throws PersistenceException {
        requireScheduleOwnerOrAdmin(doctorId);

        Doctor doctor = doctors.get(doctorId);
        WorkingSchedule schedule = new WorkingSchedule(repo.generateId(), doctor.getId(), day, start, end);

        checkFitsOneAppointment(schedule, doctor);
        checkNoOverlap(schedule);
        save(schedule);
        return schedule;
    }

    public synchronized WorkingSchedule updateHours(String scheduleId, LocalTime start, LocalTime end)
            throws PersistenceException {
        WorkingSchedule existing = get(scheduleId);
        requireScheduleOwnerOrAdmin(existing.getDoctorId());
        WorkingSchedule schedule = EntityCopier.copyOf(existing);
        schedule.updateHours(start, end);

        if (schedule.isActive()) {
            checkFitsOneAppointment(schedule, doctors.get(schedule.getDoctorId()));
            checkNoOverlap(schedule);
            checkBookingsStillFit(existing, schedule);
        }
        save(schedule);
        return schedule;
    }

    public synchronized void activate(String scheduleId) throws PersistenceException {
        WorkingSchedule existing = get(scheduleId);
        requireScheduleOwnerOrAdmin(existing.getDoctorId());
        WorkingSchedule schedule = EntityCopier.copyOf(existing);
        if (schedule.isActive()) {
            throw new InvalidOperationException("Schedule is already active.");
        }

        schedule.activate();
        checkFitsOneAppointment(schedule, doctors.get(schedule.getDoctorId()));
        checkNoOverlap(schedule);
        save(schedule);
    }

    public synchronized void deactivate(String scheduleId) throws PersistenceException {
        WorkingSchedule existing = get(scheduleId);
        requireScheduleOwnerOrAdmin(existing.getDoctorId());
        WorkingSchedule schedule = EntityCopier.copyOf(existing);
        if (!schedule.isActive()) {
            throw new InvalidOperationException("Schedule is already inactive.");
        }

        schedule.deactivate();
        checkBookingsStillFit(existing, null);
        save(schedule);
    }

    /** Removes the window completely. */
    public synchronized void delete(String scheduleId) throws PersistenceException {
        WorkingSchedule existing = get(scheduleId);
        requireScheduleOwnerOrAdmin(existing.getDoctorId());
        if (existing.isActive()) {
            checkBookingsStillFit(existing, null);
        }
        repo.delete(scheduleId);
        notifier.announce(existing);
    }

    public WorkingSchedule get(String id) {
        access.requireLogin();
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Working schedule not found."));
    }

    /** All schedules of a doctor (active and inactive), ordered by day then start time. */
    public List<WorkingSchedule> getForDoctor(String doctorId) {
        access.requireLogin();
        return repo.findByDoctor(doctorId).stream()
                .sorted(Comparator.comparing(WorkingSchedule::getDay)
                        .thenComparing(WorkingSchedule::getStartTime))
                .toList();
    }

    /** The doctor's active windows for that weekday, earliest first (empty = does not work that day). */
    public List<WorkingSchedule> findActive(String doctorId, DayOfWeek day) {
        access.requireLogin();
        return repo.findByDoctor(doctorId).stream()
                .filter(s -> s.isActive() && s.getDay() == day)
                .sorted(Comparator.comparing(WorkingSchedule::getStartTime))
                .toList();
    }


    private void requireScheduleOwnerOrAdmin(String doctorId) {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        if (access.getUser().getRole() == Role.DOCTOR
                && !doctorId.equals(access.getUser().getDoctorId())) {
            throw new exceptions.AccessDeniedException("You can only manage your own working schedule.");
        }
    }

    private void save(WorkingSchedule schedule) throws PersistenceException {
        repo.save(schedule);
        notifier.announce(schedule);
    }

    private void checkFitsOneAppointment(WorkingSchedule schedule, Doctor doctor) {
        if (schedule.slotStarts(doctor.getAppointmentMinutes()).isEmpty()) {
            throw new ValidationException("Working hours are shorter than one "
                    + doctor.getAppointmentMinutes() + "-minute appointment.");
        }
    }

    private void checkNoOverlap(WorkingSchedule schedule) {
        findActive(schedule.getDoctorId(), schedule.getDay()).stream()
                .filter(other -> !other.getId().equals(schedule.getId()) && other.overlaps(schedule))
                .findFirst()
                .ifPresent(other -> {
                    throw new InvalidOperationException("These hours overlap with the existing "
                            + other.getStartTime() + " - " + other.getEndTime() + " on "
                            + dayName(schedule.getDay()) + ".");
                });
    }

    /**
     * Refuses a change of hours that would orphan a future BOOKED appointment. Only appointments that
     * fit BEFORE the change are considered, so an old irregular booking never blocks every edit.
     * replacement is null when the window is being removed.
     */
    private void checkBookingsStillFit(WorkingSchedule current, WorkingSchedule replacement) {
        int minutes = doctors.get(current.getDoctorId()).getAppointmentMinutes();
        List<WorkingSchedule> before = findActive(current.getDoctorId(), current.getDay());
        List<WorkingSchedule> after = new ArrayList<>(before);
        after.removeIf(s -> s.getId().equals(current.getId()));
        if (replacement != null) after.add(replacement);

        LocalDateTime now = LocalDateTime.now(clock);
        List<Appointment> orphans = appointments.findByDoctor(current.getDoctorId()).stream()
                .filter(a -> a.getStatus().equals("BOOKED") && a.getDateTime().isAfter(now)
                        && a.getDateTime().getDayOfWeek() == current.getDay())
                .filter(a -> fits(a, before, minutes) && !fits(a, after, minutes))
                .sorted(Comparator.comparing(Appointment::getDateTime))
                .toList();

        if (!orphans.isEmpty()) {
            LocalDateTime first = orphans.get(0).getDateTime();
            throw new InvalidOperationException(orphans.size() + " booked appointment(s) would no longer match these "
                    + "hours (first: " + first.toLocalDate() + " at " + first.toLocalTime()
                    + "). Reschedule or cancel them first.");
        }
    }

    private static boolean fits(Appointment appointment, List<WorkingSchedule> windows, int minutes) {
        LocalTime time = appointment.getDateTime().toLocalTime();
        return windows.stream().anyMatch(w ->
                w.contains(time, appointment.getDurationMinutes()) && w.isSlotStart(time, minutes));
    }

    private static String dayName(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }
}
