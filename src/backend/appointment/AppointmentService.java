package backend.appointment;

import backend.hospital.Doctor;
import backend.hospital.Patient;
import backend.hospital.Role;
import backend.services.Access;
import backend.services.ChangeNotifier;
import backend.services.DepartmentService;
import backend.services.DoctorService;
import backend.services.EntityCopier;
import backend.services.PatientService;
import exceptions.InvalidOperationException;
import exceptions.NotFoundException;
import exceptions.PersistenceException;
import exceptions.ValidationException;
import filehandling.FileAppointmentRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Booking, rescheduling, cancelling and status changes of appointments.
 *
 * Rules enforced here (everything else lives in Appointment and its states):
 *  - the patient must exist and be active, the doctor must exist and be active
 *  - the time must be in the future, inside one of the doctor's working windows, and match a slot
 *  - a walk-in takes the current slot (or the next free one) of today, inside the working hours
 *  - a doctor cannot be double booked, and a patient cannot be in two places at once
 *  - only BOOKED appointments can be rescheduled
 *
 * Every change is made on a COPY of the appointment (see EntityCopier) so a failed save
 * never leaves a half-changed appointment in memory.
 */
public class AppointmentService {

    private static final String BOOKED = "BOOKED";

    private final FileAppointmentRepository repo;
    private final ScheduleService schedules;
    private final PatientService patients;
    private final DoctorService doctors;
    private final DepartmentService departments;
    private final Access access;
    private final ChangeNotifier notifier;
    private final Clock clock;

    public AppointmentService(FileAppointmentRepository repo, ScheduleService schedules,
                              PatientService patients, DoctorService doctors,
                              DepartmentService departments, Access access,
                              ChangeNotifier notifier) {
        this(repo, schedules, patients, doctors, departments, access, notifier, Clock.systemDefaultZone());
    }

    /** The clock can be replaced so tests can control "now". */
    public AppointmentService(FileAppointmentRepository repo, ScheduleService schedules,
                              PatientService patients, DoctorService doctors,
                              DepartmentService departments, Access access,
                              ChangeNotifier notifier, Clock clock) {
        this.repo = repo;
        this.schedules = schedules;
        this.patients = patients;
        this.doctors = doctors;
        this.departments = departments;
        this.access = access;
        this.notifier = notifier;
        this.clock = clock;
    }

    // BOOK / RESCHEDULE / CANCEL

    /**
     * Books an appointment with a doctor, or with a department (then the first active doctor of
     * that department who is free at that time is assigned). Give doctorId, departmentId or both.
     */
    public synchronized Appointment book(String patientId, String doctorId, String departmentId,
                                         LocalDateTime dateTime, String reason)
            throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        Patient patient = patients.get(patientId);
        if (!patient.isActive()) {
            throw new InvalidOperationException("Patient is inactive.");
        }
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("Appointment reason is required.");
        }
        requireFutureTime(dateTime);

        Doctor doctor = chooseDoctor(doctorId, departmentId, dateTime);

        String problem = doctorSlotProblem(doctor, dateTime, null);
        if (problem == null) {
            problem = patientProblem(patient.getId(), dateTime, doctor.getAppointmentMinutes(), null);
        }
        if (problem != null) {
            throw new InvalidOperationException(problem);
        }

        Appointment appointment = new Appointment(repo.generateId(), patient.getId(), doctor.getId(),
                doctor.getDepartmentId(), dateTime, doctor.getAppointmentMinutes(), reason, now());

        save(appointment);
        return appointment;
    }

    /**
     * Books a patient who is here now: the slot that is running at this moment if it is free,
     * otherwise the next free slot of today. Check the patient in afterwards (see VisitService.walkIn).
     */
    public synchronized Appointment bookWalkIn(String patientId, String doctorId, String reason)
            throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        Patient patient = patients.get(patientId);
        if (!patient.isActive()) {
            throw new InvalidOperationException("Patient is inactive.");
        }
        Doctor doctor = doctors.requireActive(doctorId);
        LocalDateTime now = now();

        List<WorkingSchedule> windows = schedules.findActive(doctor.getId(), now.getDayOfWeek());
        if (windows.isEmpty()) {
            throw new InvalidOperationException(notWorkingMessage(now));
        }

        TimeSlot slot = getDaySchedule(doctor.getId(), now.toLocalDate()).stream()
                .filter(s -> !s.isOccupied() && s.end().isAfter(now))
                .filter(s -> patientProblem(patient.getId(), s.start(), doctor.getAppointmentMinutes(), null) == null)
                .findFirst()
                .orElseThrow(() -> new InvalidOperationException(
                        "No free slot is left today (working hours " + hoursText(windows) + ")."));

        Appointment appointment = Appointment.walkIn(repo.generateId(), patient.getId(), doctor.getId(),
                doctor.getDepartmentId(), slot.start(), doctor.getAppointmentMinutes(), reason, now);
        save(appointment);
        return appointment;
    }

    /** Moves a BOOKED appointment to a new time with the same doctor. */
    public synchronized Appointment reschedule(String appointmentId, LocalDateTime newDateTime)
            throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        Appointment current = get(appointmentId);
        if (!BOOKED.equals(current.getStatus())) {
            throw new InvalidOperationException(
                    "Only booked appointments can be rescheduled (current status: " + current.getStatus() + ").");
        }
        requireFutureTime(newDateTime);

        Doctor doctor = doctors.requireActive(current.getDoctorId());

        String problem = doctorSlotProblem(doctor, newDateTime, current.getId());
        if (problem == null) {
            problem = patientProblem(current.getPatientId(), newDateTime, current.getDurationMinutes(), current.getId());
        }
        if (problem != null) {
            throw new InvalidOperationException(problem);
        }

        return change(appointmentId, a -> a.reschedule(newDateTime, now()));
    }

    public synchronized Appointment cancel(String appointmentId) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        return change(appointmentId, Appointment::cancelAppointment);
    }

    // STATUS CHANGES (used by the queue and consultation workflow)

    /**
     * Checks that an appointment can be checked in right now (BOOKED and scheduled for today).
     * Returns the appointment. QueueService calls this before it creates a queue entry.
     */
    public Appointment requireCanCheckIn(String appointmentId) {
        Appointment appointment = get(appointmentId);

        if (!BOOKED.equals(appointment.getStatus())) {
            throw new InvalidOperationException(
                    "Only booked appointments can be checked in (current status: " + appointment.getStatus() + ").");
        }
        if (!appointment.getDateTime().toLocalDate().equals(today())) {
            throw new InvalidOperationException("Only today's appointments can be checked in.");
        }
        return appointment;
    }

    /** BOOKED -> CHECKED_IN. Patients should be checked in through QueueService.checkIn so they get a token. */
    public synchronized Appointment checkIn(String appointmentId) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        requireCanCheckIn(appointmentId);
        return change(appointmentId, Appointment::checkInAppointment);
    }

    /** CHECKED_IN -> IN_PROGRESS */
    public synchronized Appointment startConsultation(String appointmentId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        return change(appointmentId, Appointment::inProgressAppointment);
    }

    /** IN_PROGRESS -> COMPLETED */
    public synchronized Appointment complete(String appointmentId) throws PersistenceException {
        access.requireRole(Role.DOCTOR, Role.ADMINISTRATOR);
        return change(appointmentId, Appointment::completeAppointment);
    }

    /** BOOKED -> NO_SHOW. Only allowed once the appointment time has started. */
    public synchronized Appointment markNoShow(String appointmentId) throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        return change(appointmentId, a -> {
            a.noShowAppointment();   // throws unless BOOKED
            if (now().isBefore(a.getDateTime())) {
                throw new InvalidOperationException(
                        "An appointment cannot be marked as no-show before its start time.");
            }
        });
    }

    /**
     * Marks every BOOKED appointment whose time has fully passed as NO_SHOW.
     * Returns how many were changed.
     */
    public synchronized int markMissedAppointmentsAsNoShow() throws PersistenceException {
        access.requireRole(Role.RECEPTIONIST, Role.ADMINISTRATOR);

        LocalDateTime now = now();
        List<Appointment> missed = repo.findAll().stream()
                .filter(a -> BOOKED.equals(a.getStatus()) && a.getEndDateTime().isBefore(now))
                .toList();

        for (Appointment appointment : missed) {
            change(appointment.getId(), Appointment::noShowAppointment);
        }
        return missed.size();
    }

    // VIEWS

    public Appointment get(String id) {
        access.requireLogin();
        Appointment appointment = repo.findById(id)
                .orElseThrow(() -> new NotFoundException("Appointment not found."));
        if (access.getUser().getRole() == Role.DOCTOR) {
            String own = access.getUser().getDoctorId();
            if (own == null || !own.equals(appointment.getDoctorId()))
                throw new exceptions.AccessDeniedException("You can only access your own appointments.");
        }
        return appointment;
    }

    /**
     * Flexible search used by the schedule screens. Every argument may be null (= no filter).
     * from/to are dates, both included. status is e.g. "BOOKED". Result is ordered by time.
     */
    public List<Appointment> find(LocalDate from, LocalDate to, String doctorId,
                                  String patientId, String status) {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        if (access.getUser().getRole() == Role.DOCTOR) {
            String ownDoctorId = access.getUser().getDoctorId();
            if (ownDoctorId == null) {
                throw new exceptions.AccessDeniedException("This doctor account is not linked to a doctor profile. Contact the administrator.");
            }
            if (doctorId != null && !doctorId.equals(ownDoctorId)) {
                throw new exceptions.AccessDeniedException("You can only access your own appointments.");
            }
            doctorId = ownDoctorId;
        }

        if (from != null && to != null && to.isBefore(from)) {
            throw new ValidationException("The end date cannot be before the start date.");
        }

        final String scopedDoctorId = doctorId;
        return repo.findAll().stream()
                .filter(a -> from == null || !a.getDateTime().toLocalDate().isBefore(from))
                .filter(a -> to == null || !a.getDateTime().toLocalDate().isAfter(to))
                .filter(a -> scopedDoctorId == null || scopedDoctorId.equals(a.getDoctorId()))
                .filter(a -> patientId == null || patientId.equals(a.getPatientId()))
                .filter(a -> status == null || a.getStatus().equalsIgnoreCase(status))
                .sorted(Comparator.comparing(Appointment::getDateTime).thenComparing(Appointment::getId))
                .toList();
    }

    public List<Appointment> findByDate(LocalDate date) {
        return find(date, date, null, null, null);
    }

    public List<Appointment> findByDoctor(String doctorId) {
        return find(null, null, doctorId, null, null);
    }

    public List<Appointment> findByPatient(String patientId) {
        return find(null, null, null, patientId, null);
    }

    /** Every slot of the doctor's day, free or occupied (empty when the doctor does not work that day). */
    public List<TimeSlot> getDaySchedule(String doctorId, LocalDate date) {
        access.requireRole(Role.ADMINISTRATOR, Role.RECEPTIONIST, Role.DOCTOR);
        if (access.getUser().getRole() == Role.DOCTOR) {
            String ownDoctorId = access.getUser().getDoctorId();
            if (ownDoctorId == null || (doctorId != null && !doctorId.equals(ownDoctorId))) {
                throw new exceptions.AccessDeniedException("You can only access your own schedule.");
            }
            doctorId = ownDoctorId;
        }
        Doctor doctor = doctors.get(doctorId);
        List<WorkingSchedule> windows = schedules.findActive(doctor.getId(), date.getDayOfWeek());
        if (windows.isEmpty()) {
            return List.of();
        }

        List<Appointment> occupying = repo.findByDoctor(doctor.getId()).stream()
                .filter(a -> a.occupiesSlot() && a.getDateTime().toLocalDate().equals(date))
                .toList();

        int minutes = doctor.getAppointmentMinutes();
        List<TimeSlot> slots = new ArrayList<>();

        for (WorkingSchedule window : windows) {
            for (LocalTime time : window.slotStarts(minutes)) {
                LocalDateTime start = date.atTime(time);
                LocalDateTime end = start.plusMinutes(minutes);
                Appointment occupant = occupying.stream()
                        .filter(a -> a.overlaps(start, end))
                        .findFirst()
                        .orElse(null);
                slots.add(new TimeSlot(start, end, occupant));
            }
        }
        return slots;
    }

    /** Times at which at least one active doctor of the department is free (one slot per start time). */
    public List<TimeSlot> getDepartmentSlots(String departmentId, LocalDate date) {
        Map<LocalDateTime, TimeSlot> byStart = new TreeMap<>();
        for (Doctor doctor : doctors.findByDepartment(departmentId)) {
            for (TimeSlot slot : getAvailableSlots(doctor.getId(), date)) {
                byStart.putIfAbsent(slot.start(), slot);
            }
        }
        return List.copyOf(byStart.values());
    }

    /** Free slots that can still be booked (in the future). Empty for an inactive doctor. */
    public List<TimeSlot> getAvailableSlots(String doctorId, LocalDate date) {
        Doctor doctor = doctors.get(doctorId);
        if (!doctor.isActive()) {
            return List.of();
        }

        LocalDateTime now = now();
        return getDaySchedule(doctorId, date).stream()
                .filter(slot -> !slot.isOccupied() && slot.start().isAfter(now))
                .toList();
    }

    // INTERNAL HELPERS

    /** Copy -> change -> save -> announce. If anything fails, the stored appointment stays untouched. */
    private Appointment change(String appointmentId, Consumer<Appointment> action) throws PersistenceException {
        Appointment copy = EntityCopier.copyOf(get(appointmentId));
        action.accept(copy);
        save(copy);
        return copy;
    }

    private void save(Appointment appointment) throws PersistenceException {
        repo.save(appointment);
        notifier.announce(appointment);
    }

    private Doctor chooseDoctor(String doctorId, String departmentId, LocalDateTime dateTime) {
        boolean hasDoctor = doctorId != null && !doctorId.isBlank();
        boolean hasDepartment = departmentId != null && !departmentId.isBlank();

        if (!hasDoctor && !hasDepartment) {
            throw new ValidationException("Choose a doctor or a department.");
        }

        if (hasDoctor) {
            Doctor doctor = doctors.requireActive(doctorId.trim());
            if (hasDepartment && !doctor.getDepartmentId().equals(departmentId.trim())) {
                throw new ValidationException("The doctor does not belong to the selected department.");
            }
            return doctor;
        }

        departments.get(departmentId.trim());   // NotFoundException if it does not exist

        List<Doctor> candidates = doctors.findByDepartment(departmentId.trim()).stream()
                .filter(Doctor::isActive)
                .sorted(Comparator.comparing(Doctor::getName).thenComparing(Doctor::getId))
                .toList();

        if (candidates.isEmpty()) {
            throw new InvalidOperationException("This department has no active doctors.");
        }

        return candidates.stream()
                .filter(d -> doctorSlotProblem(d, dateTime, null) == null)
                .findFirst()
                .orElseThrow(() -> new InvalidOperationException(
                        "No doctor in this department is available at the selected time."));
    }

    /** Why this doctor cannot take an appointment at 'start', or null if the slot is fine. */
    private String doctorSlotProblem(Doctor doctor, LocalDateTime start, String ignoreAppointmentId) {
        int minutes = doctor.getAppointmentMinutes();

        List<WorkingSchedule> windows = schedules.findActive(doctor.getId(), start.getDayOfWeek());
        if (windows.isEmpty()) {
            return notWorkingMessage(start);
        }

        LocalTime time = start.toLocalTime();
        // Windows do not overlap, so at most one of them can contain the time.
        WorkingSchedule window = windows.stream().filter(w -> w.contains(time, minutes)).findFirst().orElse(null);

        if (window == null) {
            return "The selected time is outside the doctor's working hours (" + hoursText(windows) + ").";
        }
        if (!window.isSlotStart(time, minutes)) {
            return "The time must match a " + minutes + "-minute slot starting at "
                    + window.getStartTime() + ".";
        }

        LocalDateTime end = start.plusMinutes(minutes);
        boolean taken = repo.findByDoctor(doctor.getId()).stream().anyMatch(a ->
                !a.getId().equals(ignoreAppointmentId) && a.occupiesSlot() && a.overlaps(start, end));

        return taken ? "This time slot is already booked." : null;
    }

    private static String notWorkingMessage(LocalDateTime time) {
        return "The doctor does not work on "
                + time.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ".";
    }

    private static String hoursText(List<WorkingSchedule> windows) {
        return windows.stream().map(w -> w.getStartTime() + " - " + w.getEndTime())
                .collect(Collectors.joining(" and "));
    }

    /** Why this patient cannot have an appointment at 'start', or null if there is no clash. */
    private String patientProblem(String patientId, LocalDateTime start, int minutes, String ignoreAppointmentId) {
        LocalDateTime end = start.plusMinutes(minutes);
        boolean clash = repo.findByPatient(patientId).stream().anyMatch(a ->
                !a.getId().equals(ignoreAppointmentId) && a.occupiesSlot() && a.overlaps(start, end));

        return clash ? "The patient already has an appointment at this time." : null;
    }

    private void requireFutureTime(LocalDateTime dateTime) {
        if (dateTime == null) {
            throw new ValidationException("Appointment date and time are required.");
        }
        if (!dateTime.isAfter(now())) {
            throw new ValidationException("Appointment time must be in the future.");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
