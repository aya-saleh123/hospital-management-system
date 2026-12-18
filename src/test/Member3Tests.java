package test;

import backend.appointment.*;
import backend.consultation.*;
import backend.hospital.*;
import backend.pharmacy.*;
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
import java.util.stream.Stream;

/**
 * Tests for Member 3: Consultations, Medical Records and Prescriptions.
 * Normal operations, invalid operations, boundary conditions, failures (rollback) and simultaneous users.
 *
 * No test library needed: run main(); it exits with code 1 if any test fails.
 * Every service test builds its own services on a temporary folder, so the real data/ folder is never touched.
 */
public class Member3Tests {

    // ------------------------------------------------------------------ tiny test framework

    interface Body { void run() throws Exception; }
    interface EnvBody { void run(Env e) throws Exception; }

    static final List<String> failures = new ArrayList<>();
    static int passed = 0;

    static void report(String name, Throwable t) {
        if (t == null) { passed++; System.out.println("PASS  " + name); return; }
        failures.add(name);
        System.out.println("FAIL  " + name + "  ->  " + t);
        StackTraceElement[] st = t.getStackTrace();
        for (int i = 0; i < Math.min(4, st.length); i++) System.out.println("        at " + st[i]);
    }

    /** A test that needs no services (entities only). */
    static void unit(String name, Body body) {
        try { body.run(); report(name, null); } catch (Throwable t) { report(name, t); }
    }

    /** A test with a fresh set of services and fresh temporary files. */
    static void test(String name, EnvBody body) {
        Env env = null;
        try { env = new Env(); body.run(env); report(name, null); }
        catch (Throwable t) { report(name, t); }
        finally { if (env != null) env.close(); }
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static void equal(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual))
            throw new AssertionError(what + ": expected <" + expected + "> but was <" + actual + ">");
    }

    static void assertThrows(Class<? extends Throwable> type, Body body) throws Exception {
        try { body.run(); }
        catch (Throwable t) {
            if (type.isInstance(t)) return;
            throw new AssertionError("expected " + type.getSimpleName() + " but got " + t);
        }
        throw new AssertionError("expected " + type.getSimpleName() + " but nothing was thrown");
    }

    /** Any failure counts (used where the exact exception type is not part of the rule). */
    static void assertFails(Body body) throws Exception {
        try { body.run(); }
        catch (AssertionError e) { throw e; }
        catch (Throwable t) { return; }
        throw new AssertionError("expected the operation to fail");
    }

    // ------------------------------------------------------------------ test environment

    static class MutableClock extends Clock {
        private volatile Instant instant = Instant.now();
        void set(LocalDateTime time) { instant = time.atZone(getZone()).toInstant(); }
        @Override public ZoneId getZone() { return ZoneId.systemDefault(); }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return instant; }
    }

    static class Env {
        final Path dir;
        final MutableClock clock = new MutableClock();
        final ChangeNotifier notifier = new ChangeNotifier();
        final Access access = new Access();

        final UserService users;
        final DepartmentService departments;
        final DoctorService doctors;
        final PatientService patients;
        final ScheduleService schedules;
        final AppointmentService appts;
        final FileAppointmentRepository apptRepo;
        final InventoryService inventory;
        final FileMedicalRecordRepository recRepo;
        final FileConsultationRepository conRepo;
        final FilePrescriptionRepository rxRepo;
        final MedicalRecordService records;
        final PrescriptionService rxService;
        final ConsultationOperations consult;
        final DispensingFacade pharmacy;

        final Doctor doc;
        final Patient p1, p2;
        final Medication para;      // 120 in stock
        final Medication insulin;   // only 3 in stock
        final LocalDate monday;
        int slot = 0;

        Env() throws Exception {
            dir = Files.createTempDirectory("m3-test");
            monday = LocalDate.now().plusDays(7).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));

            users = new UserService(new FileUserRepository(dir.resolve("users.dat")), access, notifier);
            FileDepartmentRepository depRepo = new FileDepartmentRepository(dir.resolve("departments.dat"));
            departments = new DepartmentService(depRepo, access, notifier);
            doctors = new DoctorService(new FileDoctorRepository(dir.resolve("doctors.dat")), depRepo, access, notifier);
            patients = new PatientService(new FilePatientRepository(dir.resolve("patients.dat")), access, notifier);
            apptRepo = new FileAppointmentRepository(dir.resolve("appointments.dat"));
            schedules = new ScheduleService(new FileScheduleRepository(dir.resolve("schedules.dat")), doctors, apptRepo, access, notifier, clock);
            appts = new AppointmentService(apptRepo, schedules, patients, doctors, departments, access, notifier, clock);
            inventory = new InventoryService(new FileMedicationRepository(dir.resolve("medications.dat")),
                    new FileInventoryRepository(dir.resolve("inventory.dat")), access, notifier);

            recRepo = new FileMedicalRecordRepository(dir.resolve("medical_records.dat"));
            conRepo = new FileConsultationRepository(dir.resolve("consultations.dat"));
            rxRepo = new FilePrescriptionRepository(dir.resolve("prescriptions.dat"));
            records = new MedicalRecordService(recRepo, conRepo, rxRepo, patients, access, notifier);
            rxService = new PrescriptionService(rxRepo, inventory, access);
            ConsultationService real = new ConsultationService(conRepo, patients, doctors, apptRepo, records, rxService, notifier);
            consult = new SecuredConsultationService(real, access);
            pharmacy = new DispensingFacade(rxRepo, new FileDispensingRepository(dir.resolve("dispensing.dat")),
                    inventory, access, notifier);

            users.createDefaultAdminIfMissing();
            departments.addSampleDepartmentsIfEmpty();
            loginAs(Role.ADMINISTRATOR);
            users.createUser("recep1", "password1", Role.RECEPTIONIST);
            users.createUser("pharm1", "password1", Role.PHARMACIST);
            users.createUser("acct1", "password1", Role.ACCOUNTANT);

            String cardiology = departments.findAll().stream()
                    .filter(d -> d.getName().equals("Cardiology")).map(Department::getId).findFirst().orElseThrow();
            doc = doctors.get(users.registerDoctorAccount("doctor1", "password1", "Ahmed Hassan", "01011111111",
                    cardiology, "Cardiology", 500, 15, doctors).getDoctorId());
            schedules.addSchedule(doc.getId(), DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(17, 0));

            loginAs(Role.PHARMACIST);
            para = inventory.addMedication("Paracetamol 500mg", "Analgesic", 8, 120, 30);
            insulin = inventory.addMedication("Insulin Glargine", "Diabetes", 340, 3, 10);

            loginAs(Role.RECEPTIONIST);
            p1 = patient("Mona Hassan", "01012345671");
            p2 = patient("Omar Ali", "01012345672");
        }

        Patient patient(String name, String phone) throws Exception {
            return patients.register(new Patient.Builder().name(name).phone(phone).address("12 Corniche Road")
                    .emergencyContact("01098765432").dateOfBirth(LocalDate.of(1990, 1, 1)));
        }

        void loginAs(Role role) {
            String user = switch (role) {
                case ADMINISTRATOR -> "admin";
                case RECEPTIONIST -> "recep1";
                case DOCTOR -> "doctor1";
                case PHARMACIST -> "pharm1";
                case ACCOUNTANT -> "acct1";
            };
            String pass = role == Role.ADMINISTRATOR ? "admin123" : "password1";
            check(users.login(user, pass), "login failed for " + user);
        }

        /** Books a new appointment for the patient and checks it in. Leaves the receptionist logged in. */
        String checkedIn(Patient p) throws Exception {
            loginAs(Role.RECEPTIONIST);
            clock.set(LocalDateTime.now());
            Appointment ap = appts.book(p.getId(), doc.getId(), null,
                    monday.atTime(9, 0).plusMinutes(15L * slot++), "Checkup");
            clock.set(monday.atTime(8, 0));
            appts.checkIn(ap.getId());
            return ap.getId();
        }

        /** A consultation that is IN_PROGRESS. Leaves the doctor logged in. */
        Consultation started(Patient p) throws Exception {
            String apt = checkedIn(p);
            loginAs(Role.DOCTOR);
            return consult.start(apt, doc.getId());
        }

        PrescriptionService.ItemRequest line(Medication m, int qty) {
            return new PrescriptionService.ItemRequest(m.getId(), "500mg", "3 times daily", 5, "after food", qty);
        }

        /** Makes a file unusable (a non-empty folder takes its place). Call the result to put it back. */
        Runnable breakFile(String fileName) throws IOException {
            Path file = dir.resolve(fileName);
            Path backup = dir.resolve(fileName + ".bak");
            boolean existed = Files.exists(file);
            if (existed) Files.move(file, backup);
            Files.createDirectory(file);
            Files.writeString(file.resolve("keep.txt"), "x");
            return () -> {
                try {
                    Files.deleteIfExists(file.resolve("keep.txt"));
                    Files.delete(file);
                    if (existed) Files.move(backup, file);
                } catch (IOException e) { throw new RuntimeException(e); }
            };
        }

        void close() {
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            } catch (IOException ignored) { }
        }
    }

    static Consultation newConsultation() {
        return new Consultation("CON-0001", "APT-0001", "P-0001", "D-0001");
    }

    static Prescription newPrescription() {
        return new Prescription("RX-0001", "CON-0001", "P-0001", "D-0001");
    }

    // ================================================================== ENTITY TESTS (no services)

    static void entityTests() {
        // ---------- VitalSigns ----------
        unit("VitalSigns: valid values and blood pressure text", () -> {
            VitalSigns v = new VitalSigns(120, 80, 76, 36.6, 98);
            equal("120/80", v.getBloodPressure(), "blood pressure");
            equal(76, v.getHeartRate(), "heart rate");
        });
        unit("VitalSigns: every lower and upper limit is accepted", () -> {
            new VitalSigns(50, 30, 20, 30.0, 50);
            new VitalSigns(260, 160, 250, 45.0, 100);
        });
        unit("VitalSigns: one step outside each limit is rejected", () -> {
            assertThrows(ValidationException.class, () -> new VitalSigns(49, 30, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(261, 80, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 29, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(260, 161, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 19, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 251, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, 29.9, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, 45.1, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, 36.6, 49));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, 36.6, 101));
        });
        unit("VitalSigns: diastolic must be lower than systolic; NaN/Infinity rejected", () -> {
            assertThrows(ValidationException.class, () -> new VitalSigns(100, 100, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(100, 110, 70, 36.6, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, Double.NaN, 98));
            assertThrows(ValidationException.class, () -> new VitalSigns(120, 80, 70, Double.POSITIVE_INFINITY, 98));
        });

        // ---------- ClinicalValidation ----------
        unit("ClinicalValidation: text is trimmed, repeated spaces collapsed", () -> {
            equal("chest pain", ClinicalValidation.requireText("   chest    pain  ", "Symptoms", 50), "clean text");
        });
        unit("ClinicalValidation: null/blank required text rejected, optional text becomes empty", () -> {
            assertThrows(ValidationException.class, () -> ClinicalValidation.requireText(null, "X", 10));
            assertThrows(ValidationException.class, () -> ClinicalValidation.requireText("   ", "X", 10));
            equal("", ClinicalValidation.optionalText(null, "X", 10), "optional null");
            equal("", ClinicalValidation.optionalText("   ", "X", 10), "optional blank");
        });
        unit("ClinicalValidation: maximum length is exact (limit ok, limit+1 rejected)", () -> {
            ClinicalValidation.requireText("x".repeat(10), "X", 10);
            assertThrows(ValidationException.class, () -> ClinicalValidation.requireText("x".repeat(11), "X", 10));
            assertThrows(ValidationException.class, () -> ClinicalValidation.optionalText("x".repeat(11), "X", 10));
        });
        unit("ClinicalValidation: positive / range helpers", () -> {
            ClinicalValidation.requirePositive(1, "Q");
            assertThrows(ValidationException.class, () -> ClinicalValidation.requirePositive(0, "Q"));
            assertThrows(ValidationException.class, () -> ClinicalValidation.requirePositive(-5, "Q"));
            ClinicalValidation.requireInRange(5, "Q", 5, 10);
            ClinicalValidation.requireInRange(10, "Q", 5, 10);
            assertThrows(ValidationException.class, () -> ClinicalValidation.requireInRange(4, "Q", 5, 10));
            assertThrows(ValidationException.class, () -> ClinicalValidation.requireInRange(11, "Q", 5, 10));
        });

        // ---------- Factory + MedicalTest ----------
        unit("MedicalTestFactory: every type gives the right subclass and a positive price", () -> {
            equal(LabTest.class, MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "CBC").getClass(), "lab");
            equal(ImagingTest.class, MedicalTestFactory.create(TestType.IMAGING, "CON-0001-T2", "X-ray").getClass(), "imaging");
            equal(EcgTest.class, MedicalTestFactory.create(TestType.ECG, "CON-0001-T3", "ECG").getClass(), "ecg");
            for (TestType t : TestType.values()) {
                MedicalTest m = MedicalTestFactory.create(t, "CON-0001-T9", "Test");
                check(m.getPrice() > 0, t + " price");
                check(!m.getInstructions().isBlank(), t + " instructions");
            }
        });
        unit("MedicalTestFactory: null type, blank name and bad id are rejected", () -> {
            assertThrows(ValidationException.class, () -> MedicalTestFactory.create(null, "CON-0001-T1", "x"));
            assertThrows(ValidationException.class, () -> MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "  "));
            assertThrows(ValidationException.class, () -> MedicalTestFactory.create(TestType.LAB, "bad id!", "CBC"));
            assertThrows(ValidationException.class,
                    () -> MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "x".repeat(61)));
        });
        unit("MedicalTest: REQUESTED -> RESULT_READY, then it is final", () -> {
            MedicalTest m = MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "CBC");
            equal(TestStatus.REQUESTED, m.getStatus(), "start status");
            m.recordResult("Normal");
            equal(TestStatus.RESULT_READY, m.getStatus(), "after result");
            equal("Normal", m.getResult(), "result text");
            assertThrows(InvalidOperationException.class, () -> m.recordResult("Again"));
            assertThrows(InvalidOperationException.class, m::cancel);
        });
        unit("MedicalTest: a cancelled test cannot get a result; a blank result keeps it REQUESTED", () -> {
            MedicalTest a = MedicalTestFactory.create(TestType.IMAGING, "CON-0001-T1", "X-ray");
            a.cancel();
            assertThrows(InvalidOperationException.class, () -> a.recordResult("Clear"));
            assertThrows(InvalidOperationException.class, a::cancel);
            MedicalTest b = MedicalTestFactory.create(TestType.ECG, "CON-0001-T2", "ECG");
            assertThrows(ValidationException.class, () -> b.recordResult("   "));
            equal(TestStatus.REQUESTED, b.getStatus(), "status after failed result");
            assertThrows(ValidationException.class, () -> b.recordResult("x".repeat(501)));
        });

        // ---------- Consultation ----------
        unit("Consultation: starts IN_PROGRESS and rejects invalid ids", () -> {
            equal(ConsultationStatus.IN_PROGRESS, newConsultation().getStatus(), "status");
            assertThrows(ValidationException.class, () -> new Consultation("CON-0001", null, "P-0001", "D-0001"));
            assertThrows(ValidationException.class, () -> new Consultation("CON-0001", "APT-0001", "", "D-0001"));
            assertThrows(ValidationException.class, () -> new Consultation("CON-0001", "APT-0001", "P-0001", "bad id"));
        });
        unit("Consultation: a diagnosis is required to complete", () -> {
            Consultation c = newConsultation();
            assertThrows(ValidationException.class, c::complete);
            equal(ConsultationStatus.IN_PROGRESS, c.getStatus(), "status unchanged");
            c.recordDiagnosis("Flu");
            c.complete();
            equal(ConsultationStatus.COMPLETED, c.getStatus(), "status");
            check(c.getCompletedAt() != null, "completedAt set");
        });
        unit("Consultation: after COMPLETED nothing can be edited, completed again or cancelled", () -> {
            Consultation c = newConsultation();
            c.recordDiagnosis("Flu");
            c.complete();
            assertThrows(InvalidOperationException.class, () -> c.recordSymptoms("x"));
            assertThrows(InvalidOperationException.class, () -> c.recordDiagnosis("y"));
            assertThrows(InvalidOperationException.class, () -> c.recordNotes("z"));
            assertThrows(InvalidOperationException.class, () -> c.recordVitals(new VitalSigns(120, 80, 70, 36.6, 98)));
            assertThrows(InvalidOperationException.class, c::complete);
            assertThrows(InvalidOperationException.class, c::cancel);
            assertThrows(InvalidOperationException.class, () -> c.attachPrescription("RX-0001"));
            assertThrows(InvalidOperationException.class,
                    () -> c.addTest(MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "CBC")));
        });
        unit("Consultation: after CANCELLED nothing can be edited or completed", () -> {
            Consultation c = newConsultation();
            c.recordDiagnosis("Flu");
            c.cancel();
            equal(ConsultationStatus.CANCELLED, c.getStatus(), "status");
            assertThrows(InvalidOperationException.class, c::complete);
            assertThrows(InvalidOperationException.class, () -> c.recordSymptoms("x"));
        });
        unit("Consultation: symptoms 500 / diagnosis 300 / notes 2000 character limits", () -> {
            Consultation c = newConsultation();
            c.recordSymptoms("x".repeat(500));
            assertThrows(ValidationException.class, () -> c.recordSymptoms("x".repeat(501)));
            c.recordDiagnosis("x".repeat(300));
            assertThrows(ValidationException.class, () -> c.recordDiagnosis("x".repeat(301)));
            c.recordNotes("x".repeat(2000));
            assertThrows(ValidationException.class, () -> c.recordNotes("x".repeat(2001)));
            c.recordNotes("");                       // notes are optional
            equal("", c.getNotes(), "empty notes allowed");
            assertThrows(ValidationException.class, () -> c.recordVitals(null));
        });
        unit("Consultation: test ids stay unique after a cancel; duplicates rejected; total ignores cancelled", () -> {
            Consultation c = newConsultation();
            c.addTest(MedicalTestFactory.create(TestType.LAB, c.nextTestId(), "CBC"));        // T1  120
            c.addTest(MedicalTestFactory.create(TestType.ECG, c.nextTestId(), "ECG"));        // T2  450
            c.addTest(MedicalTestFactory.create(TestType.IMAGING, c.nextTestId(), "X-ray"));  // T3  400
            equal(970.0, c.getTestsTotal(), "total with 3 tests");
            c.cancelTest("CON-0001-T2");
            equal(520.0, c.getTestsTotal(), "total without the cancelled test");
            equal("CON-0001-T4", c.nextTestId(), "next id");
            assertThrows(ValidationException.class,
                    () -> c.addTest(MedicalTestFactory.create(TestType.LAB, "CON-0001-T1", "CBC again")));
            assertThrows(ValidationException.class, () -> c.addTest(null));
            assertThrows(NotFoundException.class, () -> c.cancelTest("CON-0001-T99"));
            assertThrows(NotFoundException.class, () -> c.recordTestResult("nope", "x"));
        });
        unit("Consultation: only one prescription can be attached; lists cannot be modified from outside", () -> {
            Consultation c = newConsultation();
            c.attachPrescription("RX-0001");
            assertThrows(InvalidOperationException.class, () -> c.attachPrescription("RX-0002"));
            assertThrows(UnsupportedOperationException.class, () -> c.getTests().clear());
        });
        unit("Consultation: a result can still be recorded after COMPLETED, but not after CANCELLED", () -> {
            Consultation done = newConsultation();
            done.addTest(MedicalTestFactory.create(TestType.LAB, done.nextTestId(), "CBC"));
            done.recordDiagnosis("Flu");
            done.complete();
            done.recordTestResult("CON-0001-T1", "Normal");
            equal(TestStatus.RESULT_READY, done.getTests().get(0).getStatus(), "late result");

            Consultation cancelled = newConsultation();
            cancelled.addTest(MedicalTestFactory.create(TestType.LAB, cancelled.nextTestId(), "CBC"));
            cancelled.cancel();
            assertThrows(InvalidOperationException.class, () -> cancelled.recordTestResult("CON-0001-T1", "Normal"));
        });
        unit("Snapshot: the copy is independent of the original", () -> {
            Consultation original = newConsultation();
            original.recordNotes("original");
            Consultation copy = Snapshot.of(original);
            copy.recordNotes("changed");
            equal("original", original.getNotes(), "original untouched");
            equal("changed", copy.getNotes(), "copy changed");
            equal(original.getId(), copy.getId(), "same id");
        });

        // ---------- PrescriptionItem ----------
        unit("PrescriptionItem: duration 1..365 and quantity 1..1000 (limits and one step outside)", () -> {
            new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 1, "", 1);
            new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 365, "", 1000);
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 0, "", 1));
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 366, "", 1));
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 5, "", 0));
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 5, "", 1001));
        });
        unit("PrescriptionItem: dosage and frequency required; instructions optional but limited to 200", () -> {
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", " ", "daily", 5, "", 1));
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "", 5, "", 1));
            new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 5, null, 1);
            assertThrows(ValidationException.class,
                    () -> new PrescriptionItem("RX-0001-1", "MED-0001", "5mg", "daily", 5, "x".repeat(201), 1));
        });

        // ---------- Prescription ----------
        unit("Prescription: new prescription is PENDING; needs at least one item", () -> {
            Prescription rx = newPrescription();
            equal(PrescriptionStatus.PENDING, rx.getStatus(), "status");
            assertThrows(ValidationException.class, rx::requireAtLeastOneItem);
            rx.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            rx.requireAtLeastOneItem();
        });
        unit("Prescription: duplicate medication rejected; the 20-item limit is exact", () -> {
            Prescription rx = newPrescription();
            rx.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            assertThrows(ValidationException.class, () -> rx.addItem("MED-0001", "5mg", "daily", 3, "", 10));
            for (int i = 2; i <= 20; i++) rx.addItem("MED-" + i, "5mg", "daily", 3, "", 1);
            equal(20, rx.getItems().size(), "20 items");
            assertThrows(ValidationException.class, () -> rx.addItem("MED-21", "5mg", "daily", 3, "", 1));
        });
        unit("Prescription: partial dispensing -> PARTIALLY_DISPENSED, then the rest -> DISPENSED", () -> {
            Prescription rx = newPrescription();
            PrescriptionItem item = rx.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            rx.recordDispensing(item.getItemId(), 4);
            equal(PrescriptionStatus.PARTIALLY_DISPENSED, rx.getStatus(), "after 4");
            equal(6, item.getRemainingQuantity(), "remaining");
            rx.recordDispensing(item.getItemId(), 6);
            equal(PrescriptionStatus.DISPENSED, rx.getStatus(), "after all 10");
        });
        unit("Prescription: cannot dispense more than the prescribed quantity, zero or negative", () -> {
            Prescription rx = newPrescription();
            PrescriptionItem item = rx.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            assertThrows(InvalidOperationException.class, () -> rx.recordDispensing(item.getItemId(), 11));
            assertThrows(ValidationException.class, () -> rx.recordDispensing(item.getItemId(), 0));
            assertThrows(ValidationException.class, () -> rx.recordDispensing(item.getItemId(), -3));
            assertThrows(NotFoundException.class, () -> rx.recordDispensing("RX-0001-99", 1));
            equal(PrescriptionStatus.PENDING, rx.getStatus(), "still pending after the failures");
        });
        unit("Prescription: rejecting every item -> REJECTED; mixed reject + full dispense -> DISPENSED", () -> {
            Prescription all = newPrescription();
            PrescriptionItem a = all.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            PrescriptionItem b = all.addItem("MED-0002", "5mg", "daily", 3, "", 10);
            all.rejectItem(a.getItemId());
            equal(PrescriptionStatus.PENDING, all.getStatus(), "one rejected, one pending");
            all.rejectItem(b.getItemId());
            equal(PrescriptionStatus.REJECTED, all.getStatus(), "all rejected");

            Prescription mixed = newPrescription();
            PrescriptionItem c = mixed.addItem("MED-0001", "5mg", "daily", 3, "", 2);
            PrescriptionItem d = mixed.addItem("MED-0002", "5mg", "daily", 3, "", 2);
            mixed.rejectItem(c.getItemId());
            mixed.recordDispensing(d.getItemId(), 2);
            equal(PrescriptionStatus.DISPENSED, mixed.getStatus(), "mixed");
        });
        unit("Prescription: once the pharmacy started, no new medication and no reject of a started item", () -> {
            Prescription rx = newPrescription();
            PrescriptionItem item = rx.addItem("MED-0001", "5mg", "daily", 3, "", 10);
            rx.recordDispensing(item.getItemId(), 1);
            assertThrows(InvalidOperationException.class, () -> rx.addItem("MED-0002", "5mg", "daily", 3, "", 1));
            assertThrows(InvalidOperationException.class, () -> rx.rejectItem(item.getItemId()));
            assertThrows(UnsupportedOperationException.class, () -> rx.getItems().clear());
        });

        // ---------- MedicalRecord ----------
        unit("MedicalRecord: id is MR-<patientId>; allergies ignore case and cannot repeat", () -> {
            equal("MR-P-0001", MedicalRecord.idFor("P-0001"), "id");
            MedicalRecord r = new MedicalRecord("P-0001");
            r.addAllergy("Penicillin");
            check(r.hasAllergy("  penicillin "), "case/space-insensitive lookup");
            assertThrows(ValidationException.class, () -> r.addAllergy("PENICILLIN"));
            assertThrows(ValidationException.class, () -> r.addAllergy("  "));
            r.addAllergy("x".repeat(60));
            assertThrows(ValidationException.class, () -> r.addAllergy("y".repeat(61)));
        });
        unit("MedicalRecord: removeAllergy tells whether something was removed; visits are not duplicated", () -> {
            MedicalRecord r = new MedicalRecord("P-0001");
            r.addAllergy("Dust");
            check(r.removeAllergy("dust"), "removed");
            check(!r.removeAllergy("dust"), "nothing left to remove");
            check(!r.removeAllergy(null), "null is not an allergy");
            r.addConsultation("CON-0001");
            r.addConsultation("CON-0001");
            equal(1, r.getConsultationIds().size(), "no duplicate visits");
            assertThrows(ValidationException.class, () -> r.addConsultation("bad id"));
            assertThrows(UnsupportedOperationException.class, () -> r.getAllergies().add("x"));
        });
    }

    // ================================================================== SERVICE TESTS

    static void serviceTests() {

        // ---------- starting a consultation ----------
        test("start: creates the consultation, links the patient's file, appointment becomes IN_PROGRESS", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Consultation c = e.consult.start(apt, e.doc.getId());
            equal(e.p1.getId(), c.getPatientId(), "patient");
            equal(e.doc.getId(), c.getDoctorId(), "doctor");
            equal("IN_PROGRESS", e.appts.get(apt).getStatus(), "appointment");
            check(e.recRepo.findByPatient(e.p1.getId()).orElseThrow().getConsultationIds().contains(c.getId()),
                    "visit in the patient's file");
        });
        test("start: calling it again resumes the same consultation", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Consultation first = e.consult.start(apt, e.doc.getId());
            Consultation second = e.consult.start(apt, e.doc.getId());
            equal(first.getId(), second.getId(), "same consultation");
            equal(1, e.conRepo.findByAppointment(apt).size(), "only one stored");
        });
        test("start: BOOKED (not checked in) and unknown appointments are rejected", e -> {
            e.loginAs(Role.RECEPTIONIST);
            Appointment booked = e.appts.book(e.p1.getId(), e.doc.getId(), null, e.monday.atTime(9, 0), "Checkup");
            e.loginAs(Role.DOCTOR);
            assertThrows(InvalidOperationException.class, () -> e.consult.start(booked.getId(), e.doc.getId()));
            assertThrows(NotFoundException.class, () -> e.consult.start("APT-9999", e.doc.getId()));
            equal(0, e.conRepo.findAll().size(), "nothing stored");
        });
        test("start: an inactive doctor and another doctor's appointment are rejected", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.ADMINISTRATOR);
            String cardiology = e.doc.getDepartmentId();
            Doctor other = e.doctors.add("Sara Ali", "01022222222", cardiology, "Cardiology", 400, 15);
            assertThrows(InvalidOperationException.class, () -> e.consult.start(apt, other.getId()));
            e.loginAs(Role.DOCTOR);      // a doctor may not even try to work as somebody else
            assertThrows(AccessDeniedException.class, () -> e.consult.start(apt, other.getId()));
            e.loginAs(Role.ADMINISTRATOR);
            e.doctors.deactivate(e.doc.getId());
            e.loginAs(Role.DOCTOR);
            assertFails(() -> e.consult.start(apt, e.doc.getId()));
            equal(0, e.conRepo.findAll().size(), "nothing stored");
        });
        test("start: an inactive patient is rejected", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.RECEPTIONIST);
            e.patients.deactivate(e.p1.getId());
            e.loginAs(Role.DOCTOR);
            assertThrows(InvalidOperationException.class, () -> e.consult.start(apt, e.doc.getId()));
            equal("CHECKED_IN", e.appts.get(apt).getStatus(), "appointment untouched");
        });

        // ---------- editing a visit ----------
        test("edit: symptoms, vitals, diagnosis and notes are saved and persisted", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveSymptoms(c.getId(), "  Chest   pain ");
            e.consult.saveVitals(c.getId(), new VitalSigns(120, 80, 76, 36.6, 98));
            e.consult.saveDiagnosis(c.getId(), "Angina");
            e.consult.saveNotes(c.getId(), "Review in a week");
            Consultation reloaded = new FileConsultationRepository(e.dir.resolve("consultations.dat"))
                    .findById(c.getId()).orElseThrow();
            equal("Chest pain", reloaded.getSymptoms(), "symptoms cleaned");
            equal("120/80", reloaded.getVitals().getBloodPressure(), "vitals");
            equal("Angina", reloaded.getDiagnosis(), "diagnosis");
            equal("Review in a week", reloaded.getNotes(), "notes");
        });
        test("edit: an invalid value changes nothing and announces nothing", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveSymptoms(c.getId(), "Cough");
            AtomicInteger announcements = new AtomicInteger();
            e.notifier.subscribe(changed -> announcements.incrementAndGet());
            assertThrows(ValidationException.class, () -> e.consult.saveSymptoms(c.getId(), "   "));
            assertThrows(ValidationException.class, () -> e.consult.saveSymptoms(c.getId(), "x".repeat(501)));
            assertThrows(ValidationException.class, () -> e.consult.saveVitals(c.getId(), null));
            equal("Cough", e.consult.get(c.getId()).getSymptoms(), "symptoms unchanged");
            equal(0, announcements.get(), "announcements");
            e.consult.saveSymptoms(c.getId(), "Fever");
            equal(1, announcements.get(), "one announcement after a successful save");
        });
        test("edit: an unknown consultation id gives NotFound", e -> {
            e.loginAs(Role.DOCTOR);
            assertThrows(NotFoundException.class, () -> e.consult.saveNotes("CON-9999", "x"));
            assertThrows(NotFoundException.class, () -> e.consult.get("CON-9999"));
            assertThrows(NotFoundException.class, () -> e.consult.complete("CON-9999"));
        });

        // ---------- tests (factory) ----------
        test("tests: request, record a result, cancel; ids stay unique", e -> {
            Consultation c = e.started(e.p1);
            MedicalTest lab = e.consult.requestTest(c.getId(), TestType.LAB, "CBC");
            MedicalTest img = e.consult.requestTest(c.getId(), TestType.IMAGING, "Chest X-ray");
            check(lab instanceof LabTest && img instanceof ImagingTest, "factory subclasses");
            e.consult.cancelTest(c.getId(), img.getTestId());
            MedicalTest ecg = e.consult.requestTest(c.getId(), TestType.ECG, "ECG");
            check(!ecg.getTestId().equals(lab.getTestId()) && !ecg.getTestId().equals(img.getTestId()), "unique ids");
            e.consult.recordTestResult(c.getId(), lab.getTestId(), "Normal");
            Consultation stored = e.consult.get(c.getId());
            equal(3, stored.getTests().size(), "three tests");
            equal(570.0, stored.getTestsTotal(), "billing total (lab 120 + ecg 450, cancelled imaging excluded)");
        });
        test("tests: bad requests are rejected and nothing is saved", e -> {
            Consultation c = e.started(e.p1);
            assertThrows(ValidationException.class, () -> e.consult.requestTest(c.getId(), null, "CBC"));
            assertThrows(ValidationException.class, () -> e.consult.requestTest(c.getId(), TestType.LAB, " "));
            assertThrows(NotFoundException.class, () -> e.consult.cancelTest(c.getId(), "nope"));
            equal(0, e.consult.get(c.getId()).getTests().size(), "no tests stored");
        });
        test("tests: a result can arrive after the visit is completed; a new test cannot be requested", e -> {
            Consultation c = e.started(e.p1);
            MedicalTest lab = e.consult.requestTest(c.getId(), TestType.LAB, "CBC");
            e.consult.saveDiagnosis(c.getId(), "Anemia?");
            e.consult.complete(c.getId());
            e.consult.recordTestResult(c.getId(), lab.getTestId(), "Low hemoglobin");
            equal(TestStatus.RESULT_READY, e.consult.get(c.getId()).getTests().get(0).getStatus(), "result ready");
            assertThrows(InvalidOperationException.class, () -> e.consult.requestTest(c.getId(), TestType.LAB, "Again"));
        });

        // ---------- prescribing ----------
        test("prescribe: saved as PENDING, linked to the consultation and visible to the pharmacy", e -> {
            Consultation c = e.started(e.p1);
            Prescription rx = e.consult.prescribe(c.getId(), List.of(e.line(e.para, 15)));
            equal(PrescriptionStatus.PENDING, rx.getStatus(), "status");
            equal(c.getPatientId(), rx.getPatientId(), "same patient");
            equal(rx.getId(), e.consult.get(c.getId()).getPrescriptionId(), "linked");
            e.loginAs(Role.PHARMACIST);
            check(e.pharmacy.getPendingPrescriptions().stream().anyMatch(p -> p.getId().equals(rx.getId())),
                    "pharmacist sees it");
        });
        test("prescribe: empty / null / unknown or inactive medication / invalid line -> nothing is stored", e -> {
            Consultation c = e.started(e.p1);
            assertThrows(ValidationException.class, () -> e.consult.prescribe(c.getId(), List.of()));
            assertThrows(ValidationException.class, () -> e.consult.prescribe(c.getId(), null));
            assertThrows(ValidationException.class, () -> e.consult.prescribe(c.getId(), Arrays.asList(new PrescriptionService.ItemRequest[]{null})));
            assertThrows(NotFoundException.class, () -> e.consult.prescribe(c.getId(), List.of(
                    new PrescriptionService.ItemRequest("MED-9999", "1", "daily", 1, "", 1))));
            e.loginAs(Role.PHARMACIST);
            e.inventory.deactivateMedication(e.para.getId());
            e.loginAs(Role.DOCTOR);
            assertThrows(InvalidOperationException.class,
                    () -> e.consult.prescribe(c.getId(), List.of(e.line(e.para, 1))));
            assertThrows(ValidationException.class, () -> e.consult.prescribe(c.getId(), List.of(
                    new PrescriptionService.ItemRequest(e.insulin.getId(), "1", "daily", 0, "", 1))));   // duration 0
            equal(0, e.rxRepo.findAll().size(), "no prescription stored");
            check(e.consult.get(c.getId()).getPrescriptionId() == null, "nothing attached");
        });
        test("prescribe: only once per consultation; not after the visit is finished", e -> {
            Consultation c = e.started(e.p1);
            e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5)));
            assertThrows(InvalidOperationException.class,
                    () -> e.consult.prescribe(c.getId(), List.of(e.line(e.insulin, 1))));
            equal(1, e.rxRepo.findAll().size(), "still one prescription");
            Consultation other = e.started(e.p2);
            e.consult.cancel(other.getId());
            assertThrows(InvalidOperationException.class,
                    () -> e.consult.prescribe(other.getId(), List.of(e.line(e.para, 1))));
        });
        test("prescribe: 20 medications are accepted, 21 are rejected", e -> {
            e.loginAs(Role.PHARMACIST);
            List<Medication> meds = new ArrayList<>();
            for (int i = 1; i <= 21; i++) meds.add(e.inventory.addMedication("Med " + i, "General", 5, 10, 2));
            Consultation c = e.started(e.p1);
            List<PrescriptionService.ItemRequest> all = meds.stream().map(m -> e.line(m, 1)).toList();
            assertThrows(ValidationException.class, () -> e.consult.prescribe(c.getId(), all));
            equal(0, e.rxRepo.findAll().size(), "nothing stored after the failure");
            Prescription rx = e.consult.prescribe(c.getId(), all.subList(0, 20));
            equal(20, rx.getItems().size(), "20 items");
        });

        // ---------- completing / cancelling ----------
        test("complete: needs a diagnosis; after completing, appointment is COMPLETED and the visit is read-only", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Consultation c = e.consult.start(apt, e.doc.getId());
            assertThrows(ValidationException.class, () -> e.consult.complete(c.getId()));
            equal(ConsultationStatus.IN_PROGRESS, e.consult.get(c.getId()).getStatus(), "still in progress");
            equal("IN_PROGRESS", e.appts.get(apt).getStatus(), "appointment still in progress");
            e.consult.saveDiagnosis(c.getId(), "Flu");
            Consultation done = e.consult.complete(c.getId());
            equal(ConsultationStatus.COMPLETED, done.getStatus(), "completed");
            equal("COMPLETED", e.appts.get(apt).getStatus(), "appointment completed");
            assertThrows(InvalidOperationException.class, () -> e.consult.saveNotes(c.getId(), "late"));
            assertThrows(InvalidOperationException.class, () -> e.consult.complete(c.getId()));
            assertThrows(InvalidOperationException.class, () -> e.consult.cancel(c.getId()));
            assertThrows(InvalidOperationException.class, () -> e.consult.start(apt, e.doc.getId()));
        });
        test("cancel: the appointment stays IN_PROGRESS so a NEW consultation can start; the file lists both", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Consultation first = e.consult.start(apt, e.doc.getId());
            e.consult.cancel(first.getId());
            equal(ConsultationStatus.CANCELLED, e.consult.get(first.getId()).getStatus(), "cancelled");
            equal("IN_PROGRESS", e.appts.get(apt).getStatus(), "appointment");
            Consultation second = e.consult.start(apt, e.doc.getId());
            check(!second.getId().equals(first.getId()), "new consultation");
            List<String> ids = e.recRepo.findByPatient(e.p1.getId()).orElseThrow().getConsultationIds();
            check(ids.contains(first.getId()) && ids.contains(second.getId()), "both in the patient's file");
        });
        test("complete: cannot complete when the appointment is no longer IN_PROGRESS", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveDiagnosis(c.getId(), "Flu");
            e.loginAs(Role.ADMINISTRATOR);
            e.appts.complete(c.getAppointmentId());          // someone completed the appointment directly
            e.loginAs(Role.DOCTOR);
            assertThrows(InvalidOperationException.class, () -> e.consult.complete(c.getId()));
            equal(ConsultationStatus.IN_PROGRESS, e.consult.get(c.getId()).getStatus(), "consultation unchanged");
        });

        // ---------- history / dashboard ----------
        test("history: newest first, only that patient's visits; unknown patient gives NotFound", e -> {
            Consultation old = e.started(e.p1);
            Thread.sleep(5);
            Consultation recent = e.started(e.p1);
            e.started(e.p2);
            List<Consultation> history = e.consult.getHistory(e.p1.getId());
            equal(2, history.size(), "two visits for p1");
            equal(recent.getId(), history.get(0).getId(), "newest first");
            equal(old.getId(), history.get(1).getId(), "oldest last");
            assertThrows(NotFoundException.class, () -> e.consult.getHistory("P-9999"));
        });
        test("dashboard: countCompletedOn counts only completed visits of that day", e -> {
            Consultation a = e.started(e.p1);
            e.consult.saveDiagnosis(a.getId(), "Flu");
            e.consult.complete(a.getId());
            Consultation b = e.started(e.p2);                 // still in progress
            e.consult.saveDiagnosis(b.getId(), "Cold");
            equal(1L, e.consult.countCompletedOn(LocalDate.now()), "today");
            equal(0L, e.consult.countCompletedOn(LocalDate.now().minusDays(1)), "yesterday");
        });

        // ---------- medical record service ----------
        test("medical record: a patient without a file gets an empty one that is NOT saved by reading", e -> {
            e.loginAs(Role.DOCTOR);
            MedicalRecord r = e.records.getRecord(e.p1.getId());
            check(r.getAllergies().isEmpty() && r.getConsultationIds().isEmpty(), "empty record");
            check(e.recRepo.findByPatient(e.p1.getId()).isEmpty(), "reading did not create a file");
            assertThrows(NotFoundException.class, () -> e.records.getRecord("P-9999"));
        });
        test("medical record: allergies are added, listed, removed and persisted", e -> {
            e.loginAs(Role.DOCTOR);
            e.records.addAllergy(e.p1.getId(), "Penicillin");
            e.records.addAllergy(e.p1.getId(), "Latex");
            assertThrows(ValidationException.class, () -> e.records.addAllergy(e.p1.getId(), "penicillin"));
            assertThrows(ValidationException.class, () -> e.records.addAllergy(e.p1.getId(), " "));
            e.records.removeAllergy(e.p1.getId(), "LATEX");
            assertThrows(NotFoundException.class, () -> e.records.removeAllergy(e.p1.getId(), "Latex"));
            MedicalRecord reloaded = new FileMedicalRecordRepository(e.dir.resolve("medical_records.dat"))
                    .findByPatient(e.p1.getId()).orElseThrow();
            equal(List.of("Penicillin"), reloaded.getAllergies(), "persisted allergies");
        });
        test("medical record: history contains the file, the visits and the prescriptions of that patient only", e -> {
            Consultation c = e.started(e.p1);
            e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5)));
            Consultation other = e.started(e.p2);
            e.consult.prescribe(other.getId(), List.of(e.line(e.para, 5)));
            MedicalRecordService.History h = e.records.getHistory(e.p1.getId());
            equal(1, h.consultations().size(), "visits");
            equal(1, h.prescriptions().size(), "prescriptions");
            equal(e.p1.getId(), h.prescriptions().get(0).getPatientId(), "right patient");
        });
        test("medical record: only doctors change it; only doctors and admins read it", e -> {
            e.loginAs(Role.DOCTOR);
            e.records.addAllergy(e.p1.getId(), "Dust");
            for (Role r : new Role[]{Role.RECEPTIONIST, Role.PHARMACIST, Role.ACCOUNTANT}) {
                e.loginAs(r);
                assertThrows(AccessDeniedException.class, () -> e.records.getRecord(e.p1.getId()));
                assertThrows(AccessDeniedException.class, () -> e.records.addAllergy(e.p1.getId(), "x"));
            }
            e.loginAs(Role.ADMINISTRATOR);
            e.records.getRecord(e.p1.getId());                                   // allowed
            assertThrows(AccessDeniedException.class, () -> e.records.addAllergy(e.p1.getId(), "x"));
            e.users.logout();
            assertThrows(AccessDeniedException.class, () -> e.records.getRecord(e.p1.getId()));
        });

        // ---------- prescription service ----------
        test("prescriptions: listed newest first; doctors, pharmacists and admins may read, others may not", e -> {
            Consultation c1 = e.started(e.p1);
            Prescription older = e.consult.prescribe(c1.getId(), List.of(e.line(e.para, 5)));
            Thread.sleep(5);
            Consultation c2 = e.started(e.p1);
            Prescription newer = e.consult.prescribe(c2.getId(), List.of(e.line(e.para, 5)));
            List<Prescription> list = e.rxService.getByPatient(e.p1.getId());
            equal(newer.getId(), list.get(0).getId(), "newest first");
            equal(older.getId(), list.get(1).getId(), "oldest last");
            equal(1, e.rxService.getByConsultation(c1.getId()).size(), "by consultation");
            e.loginAs(Role.PHARMACIST);
            e.rxService.getByPatient(e.p1.getId());
            e.loginAs(Role.ADMINISTRATOR);
            e.rxService.getByPatient(e.p1.getId());
            e.loginAs(Role.RECEPTIONIST);
            assertThrows(AccessDeniedException.class, () -> e.rxService.getByPatient(e.p1.getId()));
            e.users.logout();
            assertThrows(AccessDeniedException.class, () -> e.rxService.get(newer.getId()));
            e.loginAs(Role.DOCTOR);
            assertThrows(NotFoundException.class, () -> e.rxService.get("RX-9999"));
        });

        // ---------- pharmacy integration ----------
        test("pharmacy: not enough stock gives partial fulfillment, and nothing more can be dispensed", e -> {
            Consultation c = e.started(e.p1);
            Prescription rx = e.consult.prescribe(c.getId(), List.of(e.line(e.insulin, 5)));   // only 3 in stock
            String itemId = rx.getItems().get(0).getItemId();
            e.loginAs(Role.PHARMACIST);
            e.pharmacy.dispenseAvailable(rx.getId(), itemId);
            Prescription after = e.pharmacy.getPrescription(rx.getId());
            equal(PrescriptionStatus.PARTIALLY_DISPENSED, after.getStatus(), "status");
            equal(3, after.getItems().get(0).getDispensedQty(), "dispensed what was in stock");
            assertFails(() -> e.pharmacy.dispense(rx.getId(), itemId, 1));                     // stock is 0 now
            equal(3, e.pharmacy.getPrescription(rx.getId()).getItems().get(0).getDispensedQty(), "unchanged");
            e.loginAs(Role.DOCTOR);
            assertThrows(InvalidOperationException.class,
                    () -> e.consult.prescribe(c.getId(), List.of(e.line(e.para, 1))));         // already has one
        });
        test("pharmacy: dispensing more than the prescribed quantity is rejected", e -> {
            Consultation c = e.started(e.p1);
            Prescription rx = e.consult.prescribe(c.getId(), List.of(e.line(e.para, 10)));
            e.loginAs(Role.PHARMACIST);
            assertFails(() -> e.pharmacy.dispense(rx.getId(), rx.getItems().get(0).getItemId(), 11));
            equal(PrescriptionStatus.PENDING, e.pharmacy.getPrescription(rx.getId()).getStatus(), "still pending");
        });

        // ---------- the Protection Proxy ----------
        test("proxy: every doctor-only operation is refused for every other role and for a logged-out user", e -> {
            Consultation c = e.started(e.p1);
            String apt = c.getAppointmentId();
            List<Body> doctorOnly = new ArrayList<>();
            doctorOnly.add(() -> e.consult.start(apt, e.doc.getId()));
            doctorOnly.add(() -> e.consult.saveSymptoms(c.getId(), "x"));
            doctorOnly.add(() -> e.consult.saveVitals(c.getId(), new VitalSigns(120, 80, 70, 36.6, 98)));
            doctorOnly.add(() -> e.consult.saveDiagnosis(c.getId(), "x"));
            doctorOnly.add(() -> e.consult.saveNotes(c.getId(), "x"));
            doctorOnly.add(() -> e.consult.requestTest(c.getId(), TestType.LAB, "CBC"));
            doctorOnly.add(() -> e.consult.cancelTest(c.getId(), "CON-0001-T1"));
            doctorOnly.add(() -> e.consult.recordTestResult(c.getId(), "CON-0001-T1", "x"));
            doctorOnly.add(() -> e.consult.prescribe(c.getId(), List.of(e.line(e.para, 1))));
            doctorOnly.add(() -> e.consult.complete(c.getId()));
            doctorOnly.add(() -> e.consult.cancel(c.getId()));
            for (Role r : Role.values()) {
                if (r == Role.DOCTOR || r == Role.ADMINISTRATOR) continue;   // administrators have an override
                e.loginAs(r);
                for (Body op : doctorOnly) assertThrows(AccessDeniedException.class, op);
            }
            e.users.logout();
            for (Body op : doctorOnly) assertThrows(AccessDeniedException.class, op);
            // nothing was changed by any of the refused calls
            e.loginAs(Role.DOCTOR);
            Consultation unchanged = e.consult.get(c.getId());
            check(unchanged.getSymptoms().isEmpty() && unchanged.getTests().isEmpty()
                    && unchanged.getPrescriptionId() == null, "refused calls changed nothing");
            e.loginAs(Role.ADMINISTRATOR);
            equal("x", e.consult.saveNotes(c.getId(), "x").getNotes(), "the administrator override works");
        });
        test("proxy: get / history are for doctors and admins; the dashboard count needs any login", e -> {
            Consultation c = e.started(e.p1);
            e.loginAs(Role.ADMINISTRATOR);
            e.consult.get(c.getId());
            e.consult.getHistory(e.p1.getId());
            for (Role r : new Role[]{Role.RECEPTIONIST, Role.PHARMACIST, Role.ACCOUNTANT}) {
                e.loginAs(r);
                assertThrows(AccessDeniedException.class, () -> e.consult.get(c.getId()));
                assertThrows(AccessDeniedException.class, () -> e.consult.getHistory(e.p1.getId()));
                e.consult.countCompletedOn(LocalDate.now());          // allowed for any logged-in user
            }
            e.users.logout();
            assertThrows(AccessDeniedException.class, () -> e.consult.countCompletedOn(LocalDate.now()));
        });

        // ---------- failures (Scenario 2): nothing half-saved ----------
        test("failure: if the patient's file cannot be saved, start() undoes the consultation", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Runnable restore = e.breakFile("medical_records.dat");
            try {
                assertThrows(PersistenceException.class, () -> e.consult.start(apt, e.doc.getId()));
                equal(0, e.conRepo.findAll().size(), "no orphan consultation");
                equal("CHECKED_IN", e.appts.get(apt).getStatus(), "appointment untouched");
            } finally { restore.run(); }
            Consultation c = e.consult.start(apt, e.doc.getId());                 // works once the file is back
            equal(ConsultationStatus.IN_PROGRESS, c.getStatus(), "retry works");
        });
        test("failure: if the appointment cannot be saved, start() undoes the consultation and the file entry", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            Runnable restore = e.breakFile("appointments.dat");
            try {
                assertThrows(PersistenceException.class, () -> e.consult.start(apt, e.doc.getId()));
                equal(0, e.conRepo.findAll().size(), "no orphan consultation");
                check(e.recRepo.findByPatient(e.p1.getId()).isEmpty(), "patient's file entry undone");
                equal("CHECKED_IN", e.appts.get(apt).getStatus(), "appointment state restored in memory");
            } finally { restore.run(); }
            e.consult.start(apt, e.doc.getId());                                  // retry works
            equal("IN_PROGRESS", e.appts.get(apt).getStatus(), "appointment moved after the retry");
        });
        test("failure: if linking fails, prescribe() deletes the prescription it just saved", e -> {
            Consultation c = e.started(e.p1);
            Runnable restore = e.breakFile("consultations.dat");
            try {
                assertThrows(PersistenceException.class,
                        () -> e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5))));
                equal(0, e.rxRepo.findAll().size(), "no orphan prescription");
            } finally { restore.run(); }
            check(e.consult.get(c.getId()).getPrescriptionId() == null, "consultation has no prescription");
            e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5)));           // retry works
        });
        test("failure: if the appointment cannot be saved, complete() puts the consultation back to IN_PROGRESS", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveDiagnosis(c.getId(), "Flu");
            Runnable restore = e.breakFile("appointments.dat");
            try {
                assertThrows(PersistenceException.class, () -> e.consult.complete(c.getId()));
                equal(ConsultationStatus.IN_PROGRESS, e.consult.get(c.getId()).getStatus(), "consultation rolled back");
                equal("IN_PROGRESS", e.appts.get(c.getAppointmentId()).getStatus(), "appointment rolled back");
            } finally { restore.run(); }
            Consultation done = e.consult.complete(c.getId());                    // retry works
            equal(ConsultationStatus.COMPLETED, done.getStatus(), "completed after the retry");
        });
        test("failure: a failed edit leaves the stored consultation unchanged and announces nothing", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveNotes(c.getId(), "before");
            AtomicInteger announcements = new AtomicInteger();
            e.notifier.subscribe(changed -> announcements.incrementAndGet());
            Runnable restore = e.breakFile("consultations.dat");
            try {
                assertThrows(PersistenceException.class, () -> e.consult.saveNotes(c.getId(), "after"));
                assertThrows(PersistenceException.class, () -> e.consult.requestTest(c.getId(), TestType.LAB, "CBC"));
            } finally { restore.run(); }
            equal("before", e.consult.get(c.getId()).getNotes(), "notes unchanged");
            equal(0, e.consult.get(c.getId()).getTests().size(), "no test added");
            equal(0, announcements.get(), "announcements");
        });
        test("failure: a corrupted data file is reported as PersistenceException, not a crash", e -> {
            Path bad = e.dir.resolve("corrupt.dat");
            Files.write(bad, new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
            assertThrows(PersistenceException.class, () -> new FileConsultationRepository(bad));
            assertThrows(PersistenceException.class, () -> new FilePrescriptionRepository(bad));
            assertThrows(PersistenceException.class, () -> new FileMedicalRecordRepository(bad));
        });
        test("persistence: everything survives a restart (new repositories on the same files)", e -> {
            Consultation c = e.started(e.p1);
            e.consult.saveDiagnosis(c.getId(), "Flu");
            e.consult.requestTest(c.getId(), TestType.ECG, "ECG");
            Prescription rx = e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5)));
            e.consult.complete(c.getId());
            e.records.addAllergy(e.p1.getId(), "Dust");
            Consultation c2 = new FileConsultationRepository(e.dir.resolve("consultations.dat")).findById(c.getId()).orElseThrow();
            equal(ConsultationStatus.COMPLETED, c2.getStatus(), "status");
            equal(1, c2.getTests().size(), "tests");
            equal(TestType.ECG, c2.getTests().get(0).getType(), "test subclass restored");
            equal(rx.getId(), c2.getPrescriptionId(), "prescription link");
            check(new FilePrescriptionRepository(e.dir.resolve("prescriptions.dat")).findById(rx.getId()).isPresent(), "prescription");
            MedicalRecord rec = new FileMedicalRecordRepository(e.dir.resolve("medical_records.dat")).findByPatient(e.p1.getId()).orElseThrow();
            check(rec.hasAllergy("Dust") && rec.getConsultationIds().contains(c.getId()), "medical record");
        });

        // ---------- simultaneous users ----------
        test("simultaneous: 8 threads starting the same consultation create exactly one", e -> {
            String apt = e.checkedIn(e.p1);
            e.loginAs(Role.DOCTOR);
            int threads = 8;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Consultation>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> { go.await(); return e.consult.start(apt, e.doc.getId()); }));
            }
            go.countDown();
            Set<String> ids = new HashSet<>();
            for (Future<Consultation> f : results) ids.add(f.get(10, TimeUnit.SECONDS).getId());
            pool.shutdown();
            equal(1, ids.size(), "everybody got the same consultation");
            equal(1, e.conRepo.findByAppointment(apt).size(), "one stored");
            equal(1, e.recRepo.findByPatient(e.p1.getId()).orElseThrow().getConsultationIds().size(), "one visit in the file");
        });
        test("simultaneous: two doctors prescribing at once -> exactly one prescription is created", e -> {
            Consultation c = e.started(e.p1);
            int threads = 6;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    go.await();
                    try { e.consult.prescribe(c.getId(), List.of(e.line(e.para, 5))); return true; }
                    catch (InvalidOperationException rejected) { return false; }
                }));
            }
            go.countDown();
            int succeeded = 0;
            for (Future<Boolean> f : results) if (f.get(10, TimeUnit.SECONDS)) succeeded++;
            pool.shutdown();
            equal(1, succeeded, "successful prescribes");
            equal(1, e.rxRepo.findByConsultation(c.getId()).size(), "one prescription stored");
        });
        test("simultaneous: 20 threads saving notes never corrupt the stored consultation", e -> {
            Consultation c = e.started(e.p1);
            int threads = 20;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final int n = i;
                results.add(pool.submit(() -> {
                    go.await();
                    e.consult.saveNotes(c.getId(), "note " + n);
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> f : results) f.get(10, TimeUnit.SECONDS);      // no exception from any thread
            pool.shutdown();
            String notes = e.consult.get(c.getId()).getNotes();
            check(notes.matches("note \\d+"), "one complete note survived: " + notes);
            equal(notes, new FileConsultationRepository(e.dir.resolve("consultations.dat"))
                    .findById(c.getId()).orElseThrow().getNotes(), "file matches memory");
        });
    }

    // ------------------------------------------------------------------ run everything

    public static void main(String[] args) {
        entityTests();
        serviceTests();
        System.out.println();
        System.out.println(passed + " passed, " + failures.size() + " failed");
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("  FAILED: " + f));
            System.exit(1);
        }
    }
}
