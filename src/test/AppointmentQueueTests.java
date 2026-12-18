package test;

import backend.appointment.*;
import backend.hospital.Department;
import backend.hospital.Doctor;
import backend.hospital.Patient;
import backend.hospital.Role;
import backend.queue.*;
import backend.services.*;
import exceptions.*;
import filehandling.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for the Appointment and Queue modules (normal operations, invalid operations, boundary
 * conditions, failures and simultaneous users). No test library is needed:
 * run the main method; it exits with code 1 if any test fails.
 *
 * Every test builds its own services on a temporary folder, so the real data/ folder is never touched.
 */
public class AppointmentQueueTests {

    // ------------------------------------------------------------------ tiny test framework

    interface Body { void run() throws Exception; }
    interface EnvBody { void run(Env e) throws Exception; }

    static final List<String> failures = new ArrayList<>();
    static int passed = 0;

    static void test(String name, EnvBody body) {
        Env env = null;
        try {
            env = new Env();
            body.run(env);
            passed++;
            System.out.println("PASS  " + name);
        } catch (Throwable t) {
            failures.add(name);
            System.out.println("FAIL  " + name + "  ->  " + t);
            StackTraceElement[] trace = t.getStackTrace();
            for (int i = 0; i < Math.min(4, trace.length); i++) {
                System.out.println("        at " + trace[i]);
            }
        } finally {
            if (env != null) env.close();
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void equal(Object expected, Object actual, String message) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError(message + " (expected " + expected + " but was " + actual + ")");
        }
    }

    static <T extends Throwable> T assertThrows(Class<T> type, Body body) {
        try {
            body.run();
        } catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            throw new AssertionError("Expected " + type.getSimpleName() + " but got " + t, t);
        }
        throw new AssertionError("Expected " + type.getSimpleName() + " but nothing was thrown");
    }

    // ------------------------------------------------------------------ test clock

    static class MutableClock extends Clock {
        private final ZoneId zone = ZoneId.systemDefault();
        private volatile Instant instant = Instant.now();

        void set(LocalDateTime time) { instant = time.atZone(zone).toInstant(); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return instant; }
    }

    // ------------------------------------------------------------------ test environment

    static class Env {
        final Path dir;
        final Path appointmentDir;
        final Path queueDir;
        final MutableClock clock = new MutableClock();
        final ChangeNotifier notifier = new ChangeNotifier();
        final Access access = new Access();

        final UserService users;
        final DepartmentService departments;
        final DoctorService doctors;
        final PatientService patients;
        final ScheduleService schedules;
        final AppointmentService appointments;
        final QueueService queue;
        final FileAppointmentRepository appointmentRepo;
        final FileQueueRepository queueRepo;

        final Doctor d1;   // Cardiology, 30-minute slots, Monday 09:00-12:00   (6 slots)
        final Doctor d2;   // Cardiology, 15-minute slots, Monday 09:00-17:00   (32 slots)
        final Doctor d3;   // Pediatrics, 30-minute slots, Tuesday 09:00-12:00
        final Patient p1, p2, p3, p4;
        final LocalDate monday;
        final LocalDate tuesday;

        Env() throws Exception {
            dir = Files.createTempDirectory("hms-test");
            appointmentDir = dir.resolve("appointments");
            queueDir = dir.resolve("queue");
            monday = LocalDate.now().plusDays(7).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
            tuesday = monday.plusDays(1);

            users = new UserService(new FileUserRepository(dir.resolve("users.dat")), access, notifier);
            FileDepartmentRepository departmentRepo = new FileDepartmentRepository(dir.resolve("departments.dat"));
            departments = new DepartmentService(departmentRepo, access, notifier);
            doctors = new DoctorService(new FileDoctorRepository(dir.resolve("doctors.dat")), departmentRepo, access, notifier);
            patients = new PatientService(new FilePatientRepository(dir.resolve("patients.dat")), access, notifier);
            appointmentRepo = new FileAppointmentRepository(appointmentDir.resolve("appointments.dat"));
            schedules = new ScheduleService(new FileScheduleRepository(dir.resolve("schedules.dat")), doctors, appointmentRepo, access, notifier, clock);
            appointments = new AppointmentService(appointmentRepo, schedules, patients, doctors, departments, access, notifier, clock);
            queueRepo = new FileQueueRepository(queueDir.resolve("queue.dat"));
            queue = new QueueService(queueRepo, appointments, access, notifier, clock);

            users.createDefaultAdminIfMissing();
            departments.addSampleDepartmentsIfEmpty();
            loginAs(Role.ADMINISTRATOR);

            users.createUser("recep1", "password1", Role.RECEPTIONIST);
            users.createUser("pharm1", "password1", Role.PHARMACIST);

            d1 = doctor("doctor1", "Ahmed Hassan", "01011111111", "Cardiology", 500, 30);
            d2 = doctor("doctor2", "Sara Ali", "01022222222", "Cardiology", 400, 15);
            d3 = doctor("doctor3", "Khaled Mostafa", "01033333333", "Pediatrics", 450, 30);

            schedules.addSchedule(d1.getId(), DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0));
            schedules.addSchedule(d2.getId(), DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0));
            schedules.addSchedule(d3.getId(), DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(12, 0));

            loginAs(Role.RECEPTIONIST);
            p1 = patient("Mona Hassan", "01012345671");
            p2 = patient("Omar Ali", "01012345672");
            p3 = patient("Nour Samir", "01012345673");
            p4 = patient("Youssef Adel", "01012345674");
        }

        Doctor doctor(String username, String name, String phone, String department, double fee, int minutes)
                throws Exception {
            return doctors.get(users.registerDoctorAccount(username, "password1", name, phone, dept(department),
                    department, fee, minutes, doctors).getDoctorId());
        }

        String dept(String name) {
            return departments.findAll().stream()
                    .filter(d -> d.getName().equals(name)).map(Department::getId).findFirst().orElseThrow();
        }

        Patient patient(String name, String phone) throws Exception {
            return patients.register(new Patient.Builder()
                    .name(name).phone(phone).address("12 Corniche Road")
                    .emergencyContact("01098765432").dateOfBirth(LocalDate.of(1990, 1, 1)));
        }

        void loginAs(Role role) {
            String username = switch (role) {
                case ADMINISTRATOR -> "admin";
                case RECEPTIONIST -> "recep1";
                case DOCTOR -> "doctor1";
                case PHARMACIST -> "pharm1";
                default -> throw new IllegalArgumentException();
            };
            String password = role == Role.ADMINISTRATOR ? "admin123" : "password1";
            check(users.login(username, password), "login failed for " + username);
        }

        /** Every doctor has an own account; loginAs(DOCTOR) is the account of d1. */
        void loginDoctor(Doctor d) {
            String username = d == d1 ? "doctor1" : d == d2 ? "doctor2" : "doctor3";
            check(users.login(username, "password1"), "login failed for " + username);
        }

        LocalDateTime mon(int hour, int minute) { return monday.atTime(hour, minute); }

        Appointment book(Patient p, Doctor d, LocalDateTime time) throws Exception {
            return appointments.book(p.getId(), d.getId(), null, time, "Checkup");
        }

        /** Books (as receptionist) then moves the clock to the morning of that day. */
        Appointment bookForToday(Patient p, Doctor d, int hour, int minute) throws Exception {
            loginAs(Role.RECEPTIONIST);
            Appointment a = book(p, d, mon(hour, minute));
            clock.set(mon(8, 30));
            return a;
        }

        String status(Appointment a) { return appointments.get(a.getId()).getStatus(); }

        /** Makes every later save in that folder fail, like a disk that cannot be written. */
        void breakStorage(Path folder) throws IOException {
            if (Files.exists(folder)) deleteTree(folder);
            Files.writeString(folder, "not a folder");
        }

        void close() {
            try { deleteTree(dir); } catch (IOException ignored) { }
        }

        static void deleteTree(Path root) throws IOException {
            if (!Files.exists(root)) return;
            try (var walk = Files.walk(root)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    // ------------------------------------------------------------------ APPOINTMENT TESTS

    static void appointmentTests() {

        test("book: normal booking is saved and survives a restart", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            equal("APT-0001", a.getId(), "id");
            equal("BOOKED", a.getStatus(), "status");
            equal(e.d1.getDepartmentId(), a.getDepartmentId(), "department comes from the doctor");
            equal(30, a.getDurationMinutes(), "duration comes from the doctor");

            FileAppointmentRepository reloaded = new FileAppointmentRepository(e.appointmentDir.resolve("appointments.dat"));
            Appointment loaded = reloaded.findById("APT-0001").orElseThrow();
            equal("BOOKED", loaded.getStatus(), "status after reload");
            equal(e.mon(9, 0), loaded.getDateTime(), "time after reload");
            equal(e.p1.getId(), loaded.getPatientId(), "patient after reload");
        });

        test("book: first and last slot are valid, just outside working hours is not", e -> {
            e.book(e.p1, e.d1, e.mon(9, 0));
            e.book(e.p2, e.d1, e.mon(11, 30));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p3, e.d1, e.mon(12, 0)));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p3, e.d1, e.mon(8, 30)));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p3, e.d1, e.mon(11, 45)));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p3, e.d1, e.mon(18, 0)));
        });

        test("book: time that is not on a slot boundary is rejected", e -> {
            InvalidOperationException ex = assertThrows(InvalidOperationException.class,
                    () -> e.book(e.p1, e.d1, e.mon(9, 10)));
            check(ex.getMessage().contains("slot"), "message should mention the slot: " + ex.getMessage());
            assertThrows(InvalidOperationException.class,
                    () -> e.book(e.p1, e.d1, e.mon(9, 0).plusSeconds(30)));
        });

        test("book: doctor does not work that day", e -> {
            assertThrows(InvalidOperationException.class,
                    () -> e.book(e.p1, e.d1, e.tuesday.atTime(9, 0)));
        });

        test("book: past time and missing time are validation errors", e -> {
            assertThrows(ValidationException.class,
                    () -> e.book(e.p1, e.d1, LocalDateTime.now().minusDays(1)));
            assertThrows(ValidationException.class, () -> e.book(e.p1, e.d1, null));
            assertThrows(ValidationException.class,
                    () -> e.book(e.p1, e.d1, LocalDateTime.now(e.clock)));   // "now" is not in the future
        });

        test("book: nonexistent and inactive patient", e -> {
            assertThrows(NotFoundException.class,
                    () -> e.appointments.book("P-9999", e.d1.getId(), null, e.mon(9, 0), "Checkup"));
            e.patients.deactivate(e.p1.getId());
            assertThrows(InvalidOperationException.class, () -> e.book(e.p1, e.d1, e.mon(9, 0)));
            equal(0, e.appointmentRepo.findAll().size(), "nothing saved");
        });

        test("book: nonexistent and inactive doctor", e -> {
            assertThrows(NotFoundException.class,
                    () -> e.appointments.book(e.p1.getId(), "D-9999", null, e.mon(9, 0), "Checkup"));
            e.loginAs(Role.ADMINISTRATOR);
            e.doctors.deactivate(e.d1.getId());
            e.loginAs(Role.RECEPTIONIST);
            assertThrows(InvalidOperationException.class, () -> e.book(e.p1, e.d1, e.mon(9, 0)));
            equal(0, e.appointmentRepo.findAll().size(), "nothing saved");
        });

        test("book: needs a doctor or department, a reason, and a matching pair", e -> {
            assertThrows(ValidationException.class,
                    () -> e.appointments.book(e.p1.getId(), null, null, e.mon(9, 0), "Checkup"));
            assertThrows(ValidationException.class,
                    () -> e.appointments.book(e.p1.getId(), e.d1.getId(), null, e.mon(9, 0), "  "));
            assertThrows(ValidationException.class,
                    () -> e.appointments.book(e.p1.getId(), e.d1.getId(), e.dept("Pediatrics"), e.mon(9, 0), "Checkup"));
            assertThrows(NotFoundException.class,
                    () -> e.appointments.book(e.p1.getId(), null, "DEP-9999", e.mon(9, 0), "Checkup"));
        });

        test("book: a doctor cannot be double booked, neighbouring slots are fine", e -> {
            e.book(e.p1, e.d1, e.mon(9, 0));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p2, e.d1, e.mon(9, 0)));
            e.book(e.p2, e.d1, e.mon(9, 30));
            e.book(e.p3, e.d1, e.mon(10, 0));
            equal(3, e.appointmentRepo.findAll().size(), "three bookings");
        });

        test("book: a cancelled slot can be booked again", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.appointments.cancel(a.getId());
            Appointment again = e.book(e.p2, e.d1, e.mon(9, 0));
            equal("BOOKED", again.getStatus(), "new booking");
        });

        test("book: a patient cannot be in two places at the same time", e -> {
            e.book(e.p1, e.d1, e.mon(9, 0));                       // 09:00 - 09:30
            assertThrows(InvalidOperationException.class, () -> e.book(e.p1, e.d2, e.mon(9, 0)));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p1, e.d2, e.mon(9, 15)));
            e.book(e.p1, e.d2, e.mon(9, 30));                      // starts exactly when the first ends
        });

        test("book: by department picks the first free doctor", e -> {
            String cardiology = e.dept("Cardiology");
            Appointment a = e.appointments.book(e.p1.getId(), null, cardiology, e.mon(9, 0), "Checkup");
            equal(e.d1.getId(), a.getDoctorId(), "Ahmed (first by name) is free");
            Appointment b = e.appointments.book(e.p2.getId(), null, cardiology, e.mon(9, 0), "Checkup");
            equal(e.d2.getId(), b.getDoctorId(), "Ahmed is busy, so Sara");
            assertThrows(InvalidOperationException.class,
                    () -> e.appointments.book(e.p3.getId(), null, cardiology, e.mon(9, 0), "Checkup"));
            Appointment c = e.appointments.book(e.p3.getId(), null, cardiology, e.mon(16, 0), "Checkup");
            equal(e.d2.getId(), c.getDoctorId(), "only Sara works at 16:00");
            assertThrows(InvalidOperationException.class,
                    () -> e.appointments.book(e.p4.getId(), null, e.dept("Dermatology"), e.mon(9, 0), "Checkup"));
        });

        test("reschedule: moves the appointment and frees the old slot", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            Appointment moved = e.appointments.reschedule(a.getId(), e.mon(10, 0));
            equal(e.mon(10, 0), moved.getDateTime(), "new time");
            equal(e.mon(10, 0), e.appointments.get(a.getId()).getDateTime(), "stored time");
            e.book(e.p2, e.d1, e.mon(9, 0));   // old slot is free again
            Appointment same = e.appointments.reschedule(a.getId(), e.mon(10, 0));
            equal(e.mon(10, 0), same.getDateTime(), "moving to the same time is allowed");
        });

        test("reschedule: refused for a taken slot, outside hours, or a finished appointment", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.book(e.p2, e.d1, e.mon(9, 30));
            assertThrows(InvalidOperationException.class, () -> e.appointments.reschedule(a.getId(), e.mon(9, 30)));
            assertThrows(InvalidOperationException.class, () -> e.appointments.reschedule(a.getId(), e.mon(12, 0)));
            assertThrows(ValidationException.class, () -> e.appointments.reschedule(a.getId(), LocalDateTime.now().minusDays(1)));
            equal(e.mon(9, 0), e.appointments.get(a.getId()).getDateTime(), "time unchanged after failures");

            e.appointments.cancel(a.getId());
            assertThrows(InvalidOperationException.class, () -> e.appointments.reschedule(a.getId(), e.mon(10, 0)));
            assertThrows(NotFoundException.class, () -> e.appointments.reschedule("APT-9999", e.mon(10, 0)));
        });

        test("cancel: works once, then the appointment is final", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            equal("CANCELLED", e.appointments.cancel(a.getId()).getStatus(), "status");
            assertThrows(InvalidOperationException.class, () -> e.appointments.cancel(a.getId()));
            assertThrows(NotFoundException.class, () -> e.appointments.cancel("APT-9999"));
        });

        test("access: only receptionist/administrator book, doctor/pharmacist cannot", e -> {
            e.loginAs(Role.DOCTOR);
            assertThrows(AccessDeniedException.class, () -> e.book(e.p1, e.d1, e.mon(9, 0)));
            e.loginAs(Role.RECEPTIONIST);
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.loginAs(Role.PHARMACIST);
            assertThrows(AccessDeniedException.class, () -> e.appointments.cancel(a.getId()));
            assertThrows(AccessDeniedException.class, () -> e.appointments.reschedule(a.getId(), e.mon(10, 0)));
            e.loginAs(Role.RECEPTIONIST);
            assertThrows(AccessDeniedException.class,
                    () -> e.schedules.addSchedule(e.d1.getId(), DayOfWeek.FRIDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)));
            e.users.logout();
            assertThrows(AccessDeniedException.class, () -> e.book(e.p1, e.d1, e.mon(10, 0)));
            assertThrows(AccessDeniedException.class, () -> e.appointments.findByDate(e.monday));
        });

        test("views: day schedule, available slots and filters", e -> {
            List<TimeSlot> day = e.appointments.getDaySchedule(e.d1.getId(), e.monday);
            equal(6, day.size(), "slots 09:00 ... 11:30");
            equal(e.mon(9, 0), day.get(0).start(), "first slot");
            equal(e.mon(11, 30), day.get(5).start(), "last slot");
            equal(e.mon(12, 0), day.get(5).end(), "last slot end");

            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.book(e.p2, e.d1, e.mon(10, 0));
            day = e.appointments.getDaySchedule(e.d1.getId(), e.monday);
            check(day.get(0).isOccupied() && day.get(0).appointment().getId().equals(a.getId()), "09:00 occupied");
            check(!day.get(1).isOccupied(), "09:30 free");
            check(day.get(2).isOccupied(), "10:00 occupied");
            equal(4, e.appointments.getAvailableSlots(e.d1.getId(), e.monday).size(), "4 free slots");

            equal(0, e.appointments.getDaySchedule(e.d1.getId(), e.tuesday).size(), "does not work Tuesday");
            equal(0, e.appointments.getAvailableSlots(e.d1.getId(), e.tuesday).size(), "no slots Tuesday");

            e.appointments.cancel(a.getId());
            equal(5, e.appointments.getAvailableSlots(e.d1.getId(), e.monday).size(), "cancelled slot is free");

            e.clock.set(e.mon(10, 10));
            equal(3, e.appointments.getAvailableSlots(e.d1.getId(), e.monday).size(), "past slots are not offered (10:30, 11:00, 11:30)");

            e.loginAs(Role.ADMINISTRATOR);
            e.doctors.deactivate(e.d1.getId());
            equal(0, e.appointments.getAvailableSlots(e.d1.getId(), e.monday).size(), "inactive doctor offers no slots");
        });

        test("views: find filters by date, doctor, patient and status", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(10, 0));
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 0));
            Appointment c = e.book(e.p3, e.d2, e.mon(9, 0));
            e.appointments.cancel(c.getId());

            List<Appointment> all = e.appointments.find(e.monday, e.monday, null, null, null);
            equal(3, all.size(), "all on Monday");
            equal(b.getId(), all.get(0).getId(), "sorted by time (09:00 first)");
            equal(2, e.appointments.findByDoctor(e.d1.getId()).size(), "doctor filter");
            equal(1, e.appointments.findByPatient(e.p1.getId()).size(), "patient filter");
            equal(1, e.appointments.find(null, null, null, null, "cancelled").size(), "status filter ignores case");
            equal(0, e.appointments.find(e.tuesday, e.tuesday.plusDays(3), null, null, null).size(), "other dates");
            equal(3, e.appointments.find(e.monday.minusDays(1), e.monday.plusDays(1), null, null, null).size(), "range");
            assertThrows(ValidationException.class, () -> e.appointments.find(e.tuesday, e.monday, null, null, null));
            check(a != null, "unused");
        });

        test("schedule: rules for working hours", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            assertThrows(InvalidOperationException.class,      // overlaps 09:00 - 12:00
                    () -> e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, LocalTime.of(11, 30), LocalTime.of(15, 0)));
            assertThrows(ValidationException.class,
                    () -> e.schedules.addSchedule(e.d1.getId(), DayOfWeek.FRIDAY, LocalTime.of(9, 0), LocalTime.of(9, 20)));
            assertThrows(ValidationException.class,
                    () -> e.schedules.addSchedule(e.d1.getId(), DayOfWeek.FRIDAY, LocalTime.of(12, 0), LocalTime.of(9, 0)));
            assertThrows(NotFoundException.class,
                    () -> e.schedules.addSchedule("D-9999", DayOfWeek.FRIDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)));

            WorkingSchedule monday = e.schedules.getForDoctor(e.d1.getId()).get(0);
            e.schedules.updateHours(monday.getId(), LocalTime.of(9, 0), LocalTime.of(10, 0));
            equal(2, e.appointments.getDaySchedule(e.d1.getId(), e.monday).size(), "two slots after the change");

            e.schedules.deactivate(monday.getId());
            equal(0, e.appointments.getDaySchedule(e.d1.getId(), e.monday).size(), "inactive schedule has no slots");
            assertThrows(InvalidOperationException.class, () -> e.schedules.deactivate(monday.getId()));
            WorkingSchedule replacement = e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, LocalTime.of(9, 30), LocalTime.of(11, 0));
            assertThrows(InvalidOperationException.class, () -> e.schedules.activate(monday.getId()));
            check(replacement.isActive(), "replacement active");
        });

        test("no-show: only after the start time, only from BOOKED", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.clock.set(e.mon(8, 0));
            assertThrows(InvalidOperationException.class, () -> e.appointments.markNoShow(a.getId()));
            equal("BOOKED", e.status(a), "unchanged");
            e.clock.set(e.mon(9, 0));
            equal("NO_SHOW", e.appointments.markNoShow(a.getId()).getStatus(), "status");
            check(!e.appointments.get(a.getId()).occupiesSlot(), "slot is released");
            assertThrows(InvalidOperationException.class, () -> e.appointments.markNoShow(a.getId()));
        });

        test("no-show: sweep marks only appointments whose time has fully passed", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));    // ends 09:30
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));   // ends 10:00
            Appointment c = e.book(e.p3, e.d1, e.mon(10, 0));
            e.appointments.cancel(c.getId());
            e.clock.set(e.mon(9, 45));
            equal(1, e.appointments.markMissedAppointmentsAsNoShow(), "one marked");
            equal("NO_SHOW", e.status(a), "first");
            equal("BOOKED", e.status(b), "second is still running");
            equal("CANCELLED", e.status(c), "cancelled stays cancelled");
            equal(0, e.appointments.markMissedAppointmentsAsNoShow(), "second sweep finds nothing");
        });

        test("failure: a save that fails leaves nothing behind", e -> {
            e.breakStorage(e.appointmentDir);
            assertThrows(PersistenceException.class, () -> e.book(e.p1, e.d1, e.mon(9, 0)));
            equal(0, e.appointmentRepo.findAll().size(), "no half-saved appointment");
        });

        test("failure: cancel and reschedule that fail to save keep the old values", e -> {
            Appointment a = e.book(e.p1, e.d1, e.mon(9, 0));
            e.breakStorage(e.appointmentDir);
            assertThrows(PersistenceException.class, () -> e.appointments.cancel(a.getId()));
            equal("BOOKED", e.status(a), "still booked");
            assertThrows(PersistenceException.class, () -> e.appointments.reschedule(a.getId(), e.mon(10, 0)));
            equal(e.mon(9, 0), e.appointments.get(a.getId()).getDateTime(), "time unchanged");
            equal("BOOKED", e.status(a), "still booked");
        });
    }

    // ------------------------------------------------------------------ QUEUE TESTS

    static void queueTests() {

        test("check-in: creates a token, checks the appointment in and is saved", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            List<ChangeNotifierEvent> events = new ArrayList<>();
            e.notifier.subscribe(changed -> events.add(new ChangeNotifierEvent(changed)));

            QueueEntry entry = e.queue.checkIn(a.getId(), 0);
            equal("QUE-0001", entry.getId(), "id");
            equal(1, entry.getTokenNumber(), "token");
            equal("A-001", entry.getTokenLabel(), "label");
            equal(QueueStatus.WAITING, entry.getStatus(), "queue status");
            equal(a.getId(), entry.getAppointmentId(), "appointment");
            equal(e.d1.getId(), entry.getDoctorId(), "doctor from appointment");
            equal(e.p1.getId(), entry.getPatientId(), "patient from appointment");
            equal("CHECKED_IN", e.status(a), "appointment status");
            equal(1, e.queue.getPosition(entry.getId()), "position");
            check(events.stream().anyMatch(ev -> ev.entity instanceof QueueEntry), "queue change announced");
            check(events.stream().anyMatch(ev -> ev.entity instanceof Appointment ap && ap.getStatus().equals("CHECKED_IN")),
                    "appointment change announced");

            FileQueueRepository reloaded = new FileQueueRepository(e.queueDir.resolve("queue.dat"));
            equal(QueueStatus.WAITING, reloaded.findById("QUE-0001").orElseThrow().getStatus(), "queue after restart");
            FileAppointmentRepository reloadedAppointments = new FileAppointmentRepository(e.appointmentDir.resolve("appointments.dat"));
            equal("CHECKED_IN", reloadedAppointments.findById(a.getId()).orElseThrow().getStatus(), "appointment after restart");
        });

        test("check-in: refused twice, unknown, cancelled, other day - and nothing is created", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment cancelled = e.book(e.p2, e.d1, e.mon(9, 30));
            e.appointments.cancel(cancelled.getId());
            e.loginAs(Role.ADMINISTRATOR);
            Appointment tomorrow = e.appointments.book(e.p3.getId(), e.d3.getId(), null, e.tuesday.atTime(9, 0), "Checkup");
            e.loginAs(Role.RECEPTIONIST);

            e.queue.checkIn(a.getId(), 0);
            assertThrows(InvalidOperationException.class, () -> e.queue.checkIn(a.getId(), 0));
            assertThrows(NotFoundException.class, () -> e.queue.checkIn("APT-9999", 0));
            assertThrows(InvalidOperationException.class, () -> e.queue.checkIn(cancelled.getId(), 0));
            assertThrows(InvalidOperationException.class, () -> e.queue.checkIn(tomorrow.getId(), 0));
            equal(1, e.queue.getTodayQueue().size(), "only the first check-in created an entry");
            equal("BOOKED", e.status(tomorrow), "other day untouched");
        });

        test("check-in: invalid priority is rejected before anything changes", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            assertThrows(ValidationException.class, () -> e.queue.checkIn(a.getId(), -1));
            assertThrows(ValidationException.class, () -> e.queue.checkIn(a.getId(), 3));
            equal("BOOKED", e.status(a), "appointment untouched");
            equal(0, e.queue.getTodayQueue().size(), "no entry");
            assertThrows(ValidationException.class,
                    () -> new QueueEntry("QUE-0001", "APT-0001", "P-0001", "D-0001", 0, 0));
        });

        test("tokens: 1, 2, 3 for the whole hospital and restart every day", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d2, e.mon(9, 0));
            Appointment c = e.book(e.p3, e.d1, e.mon(9, 30));
            equal(1, e.queue.checkIn(a.getId(), 0).getTokenNumber(), "first");
            equal(2, e.queue.checkIn(b.getId(), 0).getTokenNumber(), "second (other doctor)");
            equal(3, e.queue.checkIn(c.getId(), 0).getTokenNumber(), "third");

            e.loginAs(Role.ADMINISTRATOR);
            Appointment next = e.appointments.book(e.p4.getId(), e.d3.getId(), null, e.tuesday.atTime(9, 0), "Checkup");
            e.clock.set(e.tuesday.atTime(8, 30));
            equal(1, e.queue.checkIn(next.getId(), 0).getTokenNumber(), "new day starts at 1 again");
            equal(1, e.queue.getTodayQueue().size(), "today's queue only shows today");
        });

        test("order: urgent first, then high, then normal; same priority first come first served", e -> {
            Appointment a = e.bookForToday(e.p1, e.d2, 9, 0);
            Appointment b = e.book(e.p2, e.d2, e.mon(9, 15));
            Appointment c = e.book(e.p3, e.d2, e.mon(9, 30));
            Appointment d = e.book(e.p4, e.d2, e.mon(9, 45));
            QueueEntry normal1 = e.queue.checkIn(a.getId(), 0);
            e.clock.set(e.mon(8, 31));
            QueueEntry urgent = e.queue.checkIn(b.getId(), 2);
            e.clock.set(e.mon(8, 32));
            QueueEntry high = e.queue.checkIn(c.getId(), 1);
            e.clock.set(e.mon(8, 33));
            QueueEntry normal2 = e.queue.checkIn(d.getId(), 0);

            List<String> expected = List.of(urgent.getId(), high.getId(), normal1.getId(), normal2.getId());
            equal(expected, e.queue.getWaitingPatients(e.d2.getId()).stream().map(QueueEntry::getId).toList(), "waiting order");
            equal(3, e.queue.getPosition(normal1.getId()), "position of the first normal patient");

            e.loginDoctor(e.d2);
            List<String> served = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                QueueEntry called = e.queue.callNext(e.d2.getId());
                served.add(called.getId());
                e.queue.startConsultation(called.getId());
                e.queue.completePatient(called.getId());
            }
            equal(expected, served, "call order");
        });

        test("call next: nobody waiting, one patient at a time, doctors are independent", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));
            Appointment c = e.book(e.p3, e.d2, e.mon(9, 0));
            e.queue.checkIn(a.getId(), 0);
            e.queue.checkIn(b.getId(), 0);
            e.queue.checkIn(c.getId(), 0);

            e.loginDoctor(e.d3);
            assertThrows(NotFoundException.class, () -> e.queue.callNext(e.d3.getId()));
            assertThrows(AccessDeniedException.class, () -> e.queue.callNext(e.d1.getId()));   // not their queue
            e.loginDoctor(e.d1);
            QueueEntry called = e.queue.callNext(e.d1.getId());
            equal(QueueStatus.CALLED, called.getStatus(), "called");
            equal(e.status(a), "CHECKED_IN", "appointment waits for the consultation to start");
            assertThrows(InvalidOperationException.class, () -> e.queue.callNext(e.d1.getId()));
            e.queue.startConsultation(called.getId());
            assertThrows(InvalidOperationException.class, () -> e.queue.callNext(e.d1.getId()));
            e.loginAs(Role.ADMINISTRATOR);
            equal(QueueStatus.CALLED, e.queue.callNext(e.d2.getId()).getStatus(), "the other doctor's queue is free (called by the administrator)");
        });

        test("consultation: start and complete move the appointment too", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.queue.checkIn(a.getId(), 0);
            e.loginAs(Role.DOCTOR);
            QueueEntry called = e.queue.callNext(e.d1.getId());

            assertThrows(InvalidOperationException.class, () -> e.queue.completePatient(called.getId()));   // not started yet
            QueueEntry started = e.queue.startConsultation(called.getId());
            equal(QueueStatus.IN_CONSULTATION, started.getStatus(), "queue");
            equal("IN_PROGRESS", e.status(a), "appointment");
            assertThrows(InvalidOperationException.class, () -> e.queue.startConsultation(called.getId()));

            QueueEntry done = e.queue.completePatient(called.getId());
            equal(QueueStatus.COMPLETED, done.getStatus(), "queue");
            equal("COMPLETED", e.status(a), "appointment");
            assertThrows(InvalidOperationException.class, () -> e.queue.completePatient(called.getId()));
            assertThrows(NotFoundException.class, () -> e.queue.completePatient("QUE-9999"));

            e.loginAs(Role.RECEPTIONIST);
            assertThrows(InvalidOperationException.class, () -> e.appointments.cancel(a.getId()));       // completed
            assertThrows(InvalidOperationException.class, () -> e.appointments.reschedule(a.getId(), e.mon(10, 0)));
            assertThrows(InvalidOperationException.class, () -> e.appointments.markNoShow(a.getId()));
        });

        test("checked-in appointments cannot be rescheduled or cancelled", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.queue.checkIn(a.getId(), 0);
            assertThrows(InvalidOperationException.class, () -> e.appointments.reschedule(a.getId(), e.mon(10, 0)));
            assertThrows(InvalidOperationException.class, () -> e.appointments.cancel(a.getId()));
        });

        test("no response: patient can be put back once, then must be skipped", e -> {
            Appointment a = e.bookForToday(e.p1, e.d2, 9, 0);
            Appointment b = e.book(e.p2, e.d2, e.mon(9, 15));
            Appointment c = e.book(e.p3, e.d2, e.mon(9, 30));
            QueueEntry first = e.queue.checkIn(a.getId(), 0);
            e.clock.set(e.mon(8, 31));
            QueueEntry second = e.queue.checkIn(b.getId(), 0);
            e.clock.set(e.mon(8, 32));
            QueueEntry third = e.queue.checkIn(c.getId(), 0);

            e.loginDoctor(e.d2);
            assertThrows(InvalidOperationException.class, () -> e.queue.markNoResponse(first.getId()));   // not called yet
            assertThrows(InvalidOperationException.class, () -> e.queue.requeue(first.getId()));          // still waiting

            e.queue.callNext(e.d2.getId());
            QueueEntry missed = e.queue.markNoResponse(first.getId());
            equal(QueueStatus.NO_RESPONSE, missed.getStatus(), "status");
            equal(1, missed.getMissedCalls(), "missed calls");
            equal("CHECKED_IN", e.status(a), "appointment is not a no-show");

            equal(second.getId(), e.queue.callNext(e.d2.getId()).getId(), "next patient is called");
            e.clock.set(e.mon(8, 40));
            e.queue.requeue(first.getId());
            equal(List.of(third.getId(), first.getId()),
                    e.queue.getWaitingPatients(e.d2.getId()).stream().map(QueueEntry::getId).toList(),
                    "re-queued patient goes behind the others");

            e.queue.startConsultation(second.getId());
            e.queue.completePatient(second.getId());
            e.queue.callNext(e.d2.getId());                      // third
            e.queue.skipPatient(third.getId());
            equal(first.getId(), e.queue.callNext(e.d2.getId()).getId(), "first patient is called again");
            equal(2, e.queue.markNoResponse(first.getId()).getMissedCalls(), "second miss");
            assertThrows(InvalidOperationException.class, () -> e.queue.requeue(first.getId()));
            equal(QueueStatus.SKIPPED, e.queue.skipPatient(first.getId()).getStatus(), "finally skipped");
            equal("CHECKED_IN", e.status(a), "appointment still checked in");
        });

        test("skip: waiting or called patients can be skipped, finished ones cannot", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));
            QueueEntry first = e.queue.checkIn(a.getId(), 0);
            e.clock.set(e.mon(8, 31));
            QueueEntry second = e.queue.checkIn(b.getId(), 0);

            e.queue.skipPatient(first.getId());
            equal(QueueStatus.SKIPPED, e.queue.getEntry(first.getId()).getStatus(), "skipped");
            assertThrows(InvalidOperationException.class, () -> e.queue.skipPatient(first.getId()));

            e.loginAs(Role.DOCTOR);
            equal(second.getId(), e.queue.callNext(e.d1.getId()).getId(), "skipped patient is not called");
            e.queue.startConsultation(second.getId());
            assertThrows(InvalidOperationException.class, () -> e.queue.skipPatient(second.getId()));
        });

        test("priority: can be changed only while waiting and reorders the queue", e -> {
            Appointment a = e.bookForToday(e.p1, e.d2, 9, 0);
            Appointment b = e.book(e.p2, e.d2, e.mon(9, 15));
            QueueEntry first = e.queue.checkIn(a.getId(), 0);
            e.clock.set(e.mon(8, 31));
            QueueEntry second = e.queue.checkIn(b.getId(), 0);

            equal(first.getId(), e.queue.getWaitingPatients(e.d2.getId()).get(0).getId(), "FIFO at first");
            e.queue.changePriority(second.getId(), 2);
            equal(second.getId(), e.queue.getWaitingPatients(e.d2.getId()).get(0).getId(), "urgent goes first");
            equal("Urgent", e.queue.getEntry(second.getId()).getPriorityLabel(), "label");
            assertThrows(ValidationException.class, () -> e.queue.changePriority(first.getId(), 5));
            assertThrows(ValidationException.class, () -> e.queue.changePriority(first.getId(), -1));

            e.loginDoctor(e.d2);
            e.queue.callNext(e.d2.getId());
            e.loginAs(Role.RECEPTIONIST);
            assertThrows(InvalidOperationException.class, () -> e.queue.changePriority(second.getId(), 0));
            assertThrows(NotFoundException.class, () -> e.queue.changePriority("QUE-9999", 1));
        });

        test("access: roles are enforced on every queue operation", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));
            QueueEntry entry = e.queue.checkIn(a.getId(), 0);

            e.loginAs(Role.DOCTOR);
            assertThrows(AccessDeniedException.class, () -> e.queue.checkIn(b.getId(), 0));
            assertThrows(AccessDeniedException.class, () -> e.queue.changePriority(entry.getId(), 1));
            e.loginAs(Role.RECEPTIONIST);
            assertThrows(AccessDeniedException.class, () -> e.queue.callNext(e.d1.getId()));
            assertThrows(AccessDeniedException.class, () -> e.queue.startConsultation(entry.getId()));
            assertThrows(AccessDeniedException.class, () -> e.queue.completePatient(entry.getId()));
            e.loginAs(Role.PHARMACIST);
            assertThrows(AccessDeniedException.class, () -> e.queue.skipPatient(entry.getId()));
            assertThrows(AccessDeniedException.class, () -> e.queue.getTodayQueue());   // the queue is not for the pharmacy
            e.users.logout();
            assertThrows(AccessDeniedException.class, () -> e.queue.getTodayQueue());
            assertThrows(AccessDeniedException.class, () -> e.queue.callNext(e.d1.getId()));
            e.loginAs(Role.RECEPTIONIST);
            equal("BOOKED", e.status(b), "nothing changed by the refused calls");
        });

        test("summary: counts and average wait", e -> {
            Appointment a = e.bookForToday(e.p1, e.d2, 9, 0);
            Appointment b = e.book(e.p2, e.d2, e.mon(9, 15));
            Appointment c = e.book(e.p3, e.d1, e.mon(9, 0));
            Appointment d = e.book(e.p4, e.d1, e.mon(9, 30));
            QueueEntry q1 = e.queue.checkIn(a.getId(), 0);       // 08:30
            e.clock.set(e.mon(8, 31));
            e.queue.checkIn(b.getId(), 0);                       // 08:31
            e.clock.set(e.mon(8, 32));
            e.queue.checkIn(c.getId(), 0);
            e.queue.checkIn(d.getId(), 0);

            QueueSummary before = e.queue.getSummary(null);
            equal(4, before.waiting(), "waiting");
            equal(0, before.averageWaitMinutes(), "nobody called yet");

            e.loginAs(Role.ADMINISTRATOR);
            e.clock.set(e.mon(8, 40));
            e.queue.callNext(e.d2.getId());                      // waited 10 minutes
            e.queue.startConsultation(q1.getId());
            e.clock.set(e.mon(8, 50));
            e.queue.completePatient(q1.getId());
            e.clock.set(e.mon(8, 51));
            e.queue.callNext(e.d2.getId());                      // waited 20 minutes
            e.queue.callNext(e.d1.getId());                      // waited 19 minutes (08:32 -> 08:51)

            QueueSummary all = e.queue.getSummary(null);
            equal(1, all.waiting(), "waiting");
            equal(2, all.called(), "called");
            equal(0, all.inConsultation(), "in consultation");
            equal(1, all.completed(), "completed");
            equal(16, all.averageWaitMinutes(), "average of 10, 20 and 19 minutes is 16");
        });

        test("failure: appointment save fails after the queue was saved -> everything is undone", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.breakStorage(e.appointmentDir);
            assertThrows(PersistenceException.class, () -> e.queue.checkIn(a.getId(), 0));
            equal(0, e.queue.getTodayQueue().size(), "queue entry was removed again");
            equal("BOOKED", e.status(a), "appointment unchanged");
        });

        test("failure: queue save fails -> appointment is not touched", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.breakStorage(e.queueDir);
            assertThrows(PersistenceException.class, () -> e.queue.checkIn(a.getId(), 0));
            equal(0, e.queue.getTodayQueue().size(), "no entry");
            equal("BOOKED", e.status(a), "appointment unchanged");
        });

        test("failure: consultation start fails halfway -> the queue entry is put back", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.queue.checkIn(a.getId(), 0);
            e.loginAs(Role.DOCTOR);
            QueueEntry called = e.queue.callNext(e.d1.getId());

            e.breakStorage(e.appointmentDir);
            assertThrows(PersistenceException.class, () -> e.queue.startConsultation(called.getId()));
            equal(QueueStatus.CALLED, e.queue.getEntry(called.getId()).getStatus(), "queue entry restored");
            equal("CHECKED_IN", e.status(a), "appointment unchanged");

            // the saved file also says CALLED
            FileQueueRepository reloaded = new FileQueueRepository(e.queueDir.resolve("queue.dat"));
            equal(QueueStatus.CALLED, reloaded.findById(called.getId()).orElseThrow().getStatus(), "file content");
        });

        test("failure: queue change that cannot be saved keeps the old entry", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            QueueEntry entry = e.queue.checkIn(a.getId(), 0);
            e.breakStorage(e.queueDir);
            assertThrows(PersistenceException.class, () -> e.queue.changePriority(entry.getId(), 2));
            equal(0, e.queue.getEntry(entry.getId()).getPriority(), "priority unchanged");
            e.loginAs(Role.DOCTOR);
            assertThrows(PersistenceException.class, () -> e.queue.callNext(e.d1.getId()));
            equal(QueueStatus.WAITING, e.queue.getEntry(entry.getId()).getStatus(), "still waiting");
        });

        test("simultaneous users: only one of many identical bookings succeeds", e -> {
            List<Patient> many = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                many.add(e.patient("Patient " + (char) ('A' + i), String.format("0105000%04d", i)));
            }
            e.loginAs(Role.ADMINISTRATOR);

            ExecutorService pool = Executors.newFixedThreadPool(8);
            AtomicInteger success = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            AtomicInteger unexpected = new AtomicInteger();
            CountDownLatch start = new CountDownLatch(1);
            List<Future<?>> futures = new ArrayList<>();
            for (Patient p : many) {
                futures.add(pool.submit(() -> {
                    try {
                        start.await();
                        e.book(p, e.d1, e.mon(9, 0));
                        success.incrementAndGet();
                    } catch (InvalidOperationException ex) {
                        refused.incrementAndGet();
                    } catch (Exception ex) {
                        unexpected.incrementAndGet();
                    }
                }));
            }
            start.countDown();
            for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
            pool.shutdown();

            equal(1, success.get(), "exactly one booking wins");
            equal(7, refused.get(), "the others are refused");
            equal(0, unexpected.get(), "no other errors");
            equal(1, e.appointmentRepo.findAll().size(), "one appointment stored");
        });

        test("simultaneous users: check-ins get unique tokens and only one doctor call succeeds", e -> {
            List<String> appointmentIds = new ArrayList<>();
            e.loginAs(Role.RECEPTIONIST);
            for (int i = 0; i < 12; i++) {
                Patient p = e.patient("Patient " + (char) ('A' + i), String.format("0106000%04d", i));
                appointmentIds.add(e.book(p, e.d2, e.mon(9, 0).plusMinutes(15L * i)).getId());
            }
            e.clock.set(e.mon(8, 30));
            e.loginAs(Role.ADMINISTRATOR);

            ExecutorService pool = Executors.newFixedThreadPool(4);
            List<Future<QueueEntry>> checkIns = new ArrayList<>();
            CountDownLatch start = new CountDownLatch(1);
            for (String id : appointmentIds) {
                checkIns.add(pool.submit(() -> { start.await(); return e.queue.checkIn(id, 0); }));
            }
            start.countDown();
            Set<Integer> tokens = new TreeSet<>();
            for (Future<QueueEntry> f : checkIns) tokens.add(f.get(30, TimeUnit.SECONDS).getTokenNumber());
            List<Integer> expectedTokens = new ArrayList<>();
            for (int i = 1; i <= 12; i++) expectedTokens.add(i);
            equal(expectedTokens, new ArrayList<>(tokens), "tokens 1..12, none repeated");

            AtomicInteger called = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            AtomicInteger unexpected = new AtomicInteger();
            CountDownLatch go = new CountDownLatch(1);
            List<Future<?>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                calls.add(pool.submit(() -> {
                    try {
                        go.await();
                        e.queue.callNext(e.d2.getId());
                        called.incrementAndGet();
                    } catch (InvalidOperationException ex) {
                        refused.incrementAndGet();
                    } catch (Exception ex) {
                        unexpected.incrementAndGet();
                    }
                }));
            }
            go.countDown();
            for (Future<?> f : calls) f.get(30, TimeUnit.SECONDS);
            pool.shutdown();

            equal(1, called.get(), "one call succeeds");
            equal(7, refused.get(), "the others are refused");
            equal(0, unexpected.get(), "no other errors");
            equal(1, e.queue.getSummary(e.d2.getId()).called(), "exactly one patient is CALLED");
        });
    }

    record ChangeNotifierEvent(backend.hospital.Entity entity) { }

    public static void main(String[] args) {
        System.out.println("=== Appointment tests ===");
        appointmentTests();
        System.out.println();
        System.out.println("=== Queue tests ===");
        queueTests();
        System.out.println();
        System.out.println("Passed: " + passed + "   Failed: " + failures.size());
        if (!failures.isEmpty()) {
            System.out.println("Failed tests: " + failures);
            System.exit(1);
        }
    }
}
