package test;

import backend.appointment.*;
import backend.billing.*;
import backend.consultation.*;
import backend.hospital.*;
import backend.pharmacy.*;
import backend.queue.*;
import backend.services.*;
import exceptions.*;
import filehandling.*;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.List;

import static test.AppointmentQueueTests.*;

/**
 * Tests for the whole patient journey (booking -> queue -> consultation -> pharmacy -> billing),
 * for doctors with several working windows a day, for walk-ins and for the corrected setters.
 * Run the main method; it exits with code 1 if any test fails.
 */
public class WorkflowTests {

    /** The appointment environment plus the clinical, pharmacy and billing services. */
    static class Clinic {
        final Env e;
        final InventoryService inventory;
        final FileConsultationRepository consultations;
        final PrescriptionService prescriptions;
        final ConsultationOperations consult;
        final VisitService visits;
        final DispensingFacade pharmacy;
        final BillingService billing;

        Clinic(Env e) throws Exception {
            this.e = e;
            inventory = new InventoryService(new FileMedicationRepository(e.dir.resolve("med.dat")),
                    new FileInventoryRepository(e.dir.resolve("stock.dat")), e.access, e.notifier);
            consultations = new FileConsultationRepository(e.dir.resolve("con.dat"));
            FilePrescriptionRepository rx = new FilePrescriptionRepository(e.dir.resolve("rx.dat"));
            prescriptions = new PrescriptionService(rx, inventory, e.access);
            MedicalRecordService records = new MedicalRecordService(
                    new FileMedicalRecordRepository(e.dir.resolve("rec.dat")), consultations, rx, e.patients,
                    e.access, e.notifier);
            consult = new SecuredConsultationService(new ConsultationService(consultations, e.patients, e.doctors,
                    e.appointmentRepo, records, prescriptions, e.notifier), e.access);
            visits = new VisitService(e.appointments, e.queue, consult);
            pharmacy = new DispensingFacade(rx, new FileDispensingRepository(e.dir.resolve("dsp.dat")), inventory,
                    e.access, e.notifier);
            billing = new BillingService(new FileInvoiceRepository(e.dir.resolve("inv.dat")), consultations,
                    e.doctors, prescriptions, pharmacy, inventory, e.access, e.notifier);
            inventory.seedDemoMedicationsIfEmpty();
        }
    }

    static void schedule() {
        test("windows: a morning and an evening clinic on one day are both bookable", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, LocalTime.of(17, 0), LocalTime.of(18, 0));
            List<LocalTime> starts = e.appointments.getDaySchedule(e.d1.getId(), e.monday).stream()
                    .map(s -> s.start().toLocalTime()).toList();
            equal(8, starts.size(), "6 morning + 2 evening slots");
            equal(LocalTime.of(17, 0), starts.get(6), "evening starts after the morning");
            e.book(e.p1, e.d1, e.mon(17, 30));
            InvalidOperationException gap = assertThrows(InvalidOperationException.class,
                    () -> e.book(e.p2, e.d1, e.mon(14, 0)));
            check(gap.getMessage().contains("09:00 - 12:00 and 17:00 - 18:00"), "message lists both windows: " + gap.getMessage());
        });

        test("windows: each window has its own slot grid; touching windows are allowed, overlapping are not", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, LocalTime.of(12, 0), LocalTime.of(12, 45));
            e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, LocalTime.of(17, 10), LocalTime.of(18, 10));
            e.book(e.p1, e.d1, e.mon(17, 40));
            assertThrows(InvalidOperationException.class, () -> e.book(e.p2, e.d1, e.mon(17, 30)));
            for (LocalTime[] bad : new LocalTime[][]{{LocalTime.of(8, 0), LocalTime.of(9, 30)},
                    {LocalTime.of(10, 0), LocalTime.of(11, 0)}, {LocalTime.of(8, 0), LocalTime.of(20, 0)}}) {
                assertThrows(InvalidOperationException.class,
                        () -> e.schedules.addSchedule(e.d1.getId(), DayOfWeek.MONDAY, bad[0], bad[1]));
            }
        });

        test("hours: a change that orphans a booked appointment is refused, others are allowed", e -> {
            e.book(e.p1, e.d1, e.mon(9, 30));
            e.loginAs(Role.ADMINISTRATOR);
            String id = e.schedules.getForDoctor(e.d1.getId()).get(0).getId();
            assertThrows(InvalidOperationException.class,          // shifts the grid: 09:10, 09:40 ...
                    () -> e.schedules.updateHours(id, LocalTime.of(9, 10), LocalTime.of(12, 0)));
            assertThrows(InvalidOperationException.class,
                    () -> e.schedules.updateHours(id, LocalTime.of(10, 0), LocalTime.of(12, 0)));
            assertThrows(InvalidOperationException.class, () -> e.schedules.deactivate(id));
            assertThrows(InvalidOperationException.class, () -> e.schedules.delete(id));
            equal(LocalTime.of(9, 0), e.schedules.get(id).getStartTime(), "unchanged");

            e.schedules.updateHours(id, LocalTime.of(9, 0), LocalTime.of(10, 0));      // 09:30 still fits
            e.loginAs(Role.RECEPTIONIST);
            e.appointments.cancel(e.appointments.findByPatient(e.p1.getId()).get(0).getId());
            e.loginAs(Role.ADMINISTRATOR);
            e.schedules.delete(id);
            equal(0, e.schedules.getForDoctor(e.d1.getId()).size(), "deleted");
        });

        test("department slots: the union of every free doctor's slots", e -> {
            String cardiology = e.dept("Cardiology");
            equal(32, e.appointments.getDepartmentSlots(cardiology, e.monday).size(), "Sara's 32 starts include Ahmed's 6");
            e.book(e.p1, e.d2, e.mon(9, 0));
            check(e.appointments.getDepartmentSlots(cardiology, e.monday).stream()
                    .anyMatch(s -> s.start().equals(e.mon(9, 0))), "09:00 is still offered by Ahmed");
            e.book(e.p2, e.d1, e.mon(9, 0));
            check(e.appointments.getDepartmentSlots(cardiology, e.monday).stream()
                    .noneMatch(s -> s.start().equals(e.mon(9, 0))), "nobody is free at 09:00");
        });
    }

    static void walkIns() {
        test("walk-in: takes the running slot, then the next free one, and joins the queue", e -> {
            Clinic c = new Clinic(e);
            e.clock.set(e.mon(9, 10));
            QueueEntry first = c.visits.walkIn(e.p1.getId(), e.d1.getId(), "Fever", QueuePriority.URGENT.getLevel());
            Appointment a = e.appointments.get(first.getAppointmentId());
            equal(e.mon(9, 0), a.getDateTime(), "slot that contains now");
            check(a.isWalkIn(), "marked as a walk-in");
            equal("CHECKED_IN", a.getStatus(), "checked in");
            equal(2, first.getPriority(), "priority");
            QueueEntry second = c.visits.walkIn(e.p2.getId(), e.d1.getId(), "Cough", 0);
            equal(e.mon(9, 30), e.appointments.get(second.getAppointmentId()).getDateTime(), "next free slot");
        });

        test("walk-in: refused outside the hours, on a free day, and leaves nothing behind", e -> {
            Clinic c = new Clinic(e);
            e.clock.set(e.mon(12, 0));
            assertThrows(InvalidOperationException.class, () -> c.visits.walkIn(e.p1.getId(), e.d1.getId(), "Fever", 0));
            e.clock.set(e.tuesday.atTime(9, 0));
            assertThrows(InvalidOperationException.class, () -> c.visits.walkIn(e.p1.getId(), e.d1.getId(), "Fever", 0));
            e.clock.set(e.mon(9, 0));
            assertThrows(ValidationException.class, () -> c.visits.walkIn(e.p1.getId(), e.d1.getId(), "Fever", 3));
            assertThrows(ValidationException.class, () -> c.visits.walkIn(e.p1.getId(), e.d1.getId(), " ", 0));
            equal(0, e.appointmentRepo.findAll().size(), "nothing booked");
        });

        test("walk-in: a failed check-in cancels the booking again", e -> {
            Clinic c = new Clinic(e);
            e.clock.set(e.mon(9, 0));
            e.breakStorage(e.queueDir);
            assertThrows(PersistenceException.class, () -> c.visits.walkIn(e.p1.getId(), e.d1.getId(), "Fever", 0));
            equal("CANCELLED", e.appointmentRepo.findAll().get(0).getStatus(), "slot released");
        });
    }

    static void journey() {
        test("journey: two patients from check-in to a paid invoice; the queue never gets stuck", e -> {
            Clinic c = new Clinic(e);
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));
            e.queue.checkIn(a.getId(), 0);
            QueueEntry waiting = e.queue.checkIn(b.getId(), 0);

            e.loginDoctor(e.d1);
            assertThrows(InvalidOperationException.class, () -> c.visits.startVisit(waiting.getId()));   // not called
            QueueEntry called = e.queue.callNext(e.d1.getId());
            Consultation visit = c.visits.startVisit(called.getId());
            equal(QueueStatus.IN_CONSULTATION, e.queue.getEntry(called.getId()).getStatus(), "queue");
            equal("IN_PROGRESS", e.status(a), "appointment");
            equal(visit.getId(), c.visits.startVisit(called.getId()).getId(), "pressing start again resumes");

            c.consult.saveVitals(visit.getId(), new VitalSigns(120, 80, 70, 36.8, 98));
            c.consult.requestTest(visit.getId(), TestType.LAB, "CBC");
            assertThrows(ValidationException.class, () -> c.visits.completeVisit(visit.getId()));        // no diagnosis
            c.consult.saveDiagnosis(visit.getId(), "Influenza");
            List<InventoryRow> stock = c.inventory.list("");
            InventoryRow drug = stock.stream().filter(r -> r.name().startsWith("Paracetamol")).findFirst().orElseThrow();
            InventoryRow other = stock.stream().filter(r -> r.name().startsWith("Omeprazole")).findFirst().orElseThrow();
            Prescription rx = c.consult.prescribe(visit.getId(), List.of(
                    new PrescriptionService.ItemRequest(drug.medicationId(), "1", "Daily", 5, "", 10),
                    new PrescriptionService.ItemRequest(other.medicationId(), "1", "Daily", 5, "", 5)));
            c.visits.completeVisit(visit.getId());
            equal("COMPLETED", e.status(a), "appointment");
            equal(QueueStatus.COMPLETED, e.queue.getEntry(called.getId()).getStatus(), "queue entry is finished too");
            equal(waiting.getId(), e.queue.callNext(e.d1.getId()).getId(), "the next patient can be called");

            e.loginAs(Role.ADMINISTRATOR);
            check(c.billing.getBillable().get(0).waitingForPharmacy(), "blocked by the pharmacy and says so");
            assertThrows(InvalidOperationException.class, () -> c.billing.generateForConsultation(visit.getId()));
            c.pharmacy.dispense(rx.getId(), rx.getItems().get(0).getItemId(), 10);
            c.pharmacy.reject(rx.getId(), rx.getItems().get(1).getItemId(), RejectionReason.SHORTAGE);
            check(!c.billing.getBillable().get(0).waitingForPharmacy(), "ready now");

            Invoice invoice = c.billing.generateForConsultation(visit.getId());
            equal(500.0 + 120 + 80, invoice.getTotal(), "fee + lab test + 10 x 8");
            equal(0, c.billing.getBillable().size(), "nothing left to invoice");
            c.billing.applyDiscount(invoice.getId(), new PercentageDiscount(10));
            c.billing.recordPayment(invoice.getId(), 200, PaymentMethod.CASH);
            equal(InvoiceStatus.PARTIALLY_PAID, c.billing.get(invoice.getId()).getStatus(), "partial");
            c.billing.recordPayment(invoice.getId(), 430, PaymentMethod.CREDIT_CARD);
            equal(InvoiceStatus.PAID, c.billing.get(invoice.getId()).getStatus(), "paid");
            LocalDate today = LocalDate.now();
            equal(630.0, c.billing.getRevenueByDay(today.minusDays(6), today, e.d1.getId()).get(today), "revenue today");
            equal(0.0, c.billing.getRevenueByDay(today, today, e.d2.getId()).get(today), "not the other doctor's");
            equal(1, c.billing.findInvoices(today, today, e.d1.getId()).size(), "report by doctor");
        });

        test("queue: an entry left behind by an already completed visit repairs itself on the next call", e -> {
            Clinic c = new Clinic(e);
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            Appointment b = e.book(e.p2, e.d1, e.mon(9, 30));
            e.queue.checkIn(a.getId(), 0);
            QueueEntry next = e.queue.checkIn(b.getId(), 0);
            e.loginDoctor(e.d1);
            Consultation visit = c.visits.startVisit(e.queue.callNext(e.d1.getId()).getId());
            c.consult.saveDiagnosis(visit.getId(), "Influenza");
            c.consult.complete(visit.getId());                     // the old path: the queue is not told
            equal(next.getId(), e.queue.callNext(e.d1.getId()).getId(), "not blocked");
        });

        test("queue: the administrator can work for a doctor but must name one", e -> {
            Appointment a = e.bookForToday(e.p1, e.d1, 9, 0);
            e.queue.checkIn(a.getId(), 0);
            e.loginAs(Role.ADMINISTRATOR);
            assertThrows(ValidationException.class, () -> e.queue.callNext(null));
            equal(QueueStatus.CALLED, e.queue.callNext(e.d1.getId()).getStatus(), "called");
        });
    }

    static void people() {
        test("doctor: editing the fee, duration and name really changes them; a refused edit changes nothing", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            e.doctors.update(e.d1.getId(), d -> { d.setConsultationFee(750); d.setAppointmentMinutes(20); d.setName("Dr. Ahmed O'Neil-Hassan"); });
            equal(750.0, e.doctors.get(e.d1.getId()).getConsultationFee(), "fee");
            equal(20, e.doctors.get(e.d1.getId()).getAppointmentMinutes(), "minutes");
            assertThrows(ValidationException.class, () -> e.doctors.update(e.d1.getId(),
                    d -> { d.setConsultationFee(1); d.setPhone(e.d2.getPhone()); }));
            equal(750.0, e.doctors.get(e.d1.getId()).getConsultationFee(), "fee after the refused edit");
            assertThrows(ValidationException.class, () -> e.patients.update(e.p1.getId(),
                    p -> { p.setName("Omar Ali"); p.setPhone(e.p2.getPhone()); }));
        });

        test("patient: a refused edit leaves the stored patient alone", e -> {
            assertThrows(ValidationException.class, () -> e.patients.update(e.p1.getId(),
                    p -> { p.setName(e.p2.getName()); p.setPhone(e.p2.getPhone()); }));
            equal("Mona Hassan", e.patients.get(e.p1.getId()).getName(), "name");
            e.patients.update(e.p1.getId(), p -> { p.setAddress("5 New Street"); p.setGender(Gender.FEMALE); });
            equal("5 New Street", e.patients.get(e.p1.getId()).getAddress(), "address");
        });

        test("department: rename works and refuses duplicates", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            String id = e.dept("Dentistry");
            e.departments.rename(id, "Oral Surgery");
            equal("Oral Surgery", e.departments.get(id).getName(), "renamed");
            assertThrows(ValidationException.class, () -> e.departments.rename(id, "Cardiology"));
            equal("Oral Surgery", e.departments.get(id).getName(), "unchanged after a refusal");
        });

        test("names: titles, apostrophes and hyphens are accepted, digits and symbols are not", e -> {
            for (String good : List.of("Dr. Ahmed", "O'Brien", "Anne-Marie", "J. R. Smith", "\u0645\u0646\u0649 \u062D\u0633\u0646"))
                equal(good, Validations.validateName(good), "kept");
            for (String bad : List.of("A", "R2D2", "Ali@Home", "-Ali", "Ali--Omar", "Ali '"))
                assertThrows(ValidationException.class, () -> Validations.validateName(bad));
        });

        test("search: by phone digits, by id and by name", e -> {
            equal(List.of("Omar Ali"), e.patients.search("0101234 5672").stream().map(Patient::getName).toList(), "phone");
            equal(4, e.patients.search("010123").size(), "part of a phone");
            equal(List.of("Mona Hassan"), e.patients.search("p-1").stream().map(Patient::getName).toList(), "id");
            equal(List.of("Nour Samir"), e.patients.search("nour").stream().map(Patient::getName).toList(), "name");
        });

        test("passwords: never in the file; an old plain-text account still logs in and is upgraded", e -> {
            String file = Files.readString(e.dir.resolve("users.dat"), java.nio.charset.StandardCharsets.ISO_8859_1);
            check(!file.contains("password1") && !file.contains("admin123"), "no plain text in users.dat");
            check(!e.users.login("recep1", "password2"), "wrong password");
            check(!e.users.login("recep1", null), "missing password");

            e.loginAs(Role.ADMINISTRATOR);
            User stored = e.users.findAll().stream().filter(u -> u.getUsername().equals("recep1")).findFirst().orElseThrow();
            Field password = User.class.getDeclaredField("password");
            password.setAccessible(true);
            password.set(stored, "password1");                     // as saved by the previous version
            check(e.users.login("recep1", "password1"), "old account logs in");
            check(!e.access.getUser().hasPlainTextPassword(), "and is hashed now");
            check(e.users.login("recep1", "password1"), "and still logs in");
        });

        test("doctor without a login can be given one, once", e -> {
            e.loginAs(Role.ADMINISTRATOR);
            Doctor d = e.doctors.add("Laila Fathy", "01044444444", e.dept("Neurology"), "Neurology", 300, 30);
            check(!e.users.hasLogin(d.getId()), "no login yet");
            e.users.createDoctorLogin(d.getId(), "laila", "password1", e.doctors);
            assertThrows(InvalidOperationException.class,
                    () -> e.users.createDoctorLogin(d.getId(), "laila2", "password1", e.doctors));
            check(e.users.login("laila", "password1"), "can log in");
        });

        test("files: a damaged file names itself and is not deleted", e -> {
            Path file = e.dir.resolve("broken.dat");
            Files.writeString(file, "not a data file");
            DataFileException ex = assertThrows(DataFileException.class, () -> new FilePatientRepository(file));
            equal(file, ex.getFile(), "file");
            check(Files.exists(file), "still there");
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) { out.writeObject("wrong type"); }
            Files.write(file, bytes.toByteArray());
            assertThrows(DataFileException.class, () -> new FilePatientRepository(file));
        });
    }

    public static void main(String[] args) {
        schedule();
        walkIns();
        journey();
        people();
        System.out.println("Passed: " + passed + "   Failed: " + failures.size());
        if (!failures.isEmpty()) {
            System.out.println("Failed tests: " + failures);
            System.exit(1);
        }
    }
}
