package gui;

import backend.appointment.Appointment;
import backend.billing.Invoice;
import backend.billing.Payment;
import backend.consultation.Consultation;
import backend.consultation.Prescription;
import backend.hospital.Doctor;
import backend.hospital.Role;
import backend.pharmacy.InventoryRow;
import backend.queue.QueueEntry;
import backend.queue.QueueStatus;
import backend.queue.QueueSummary;

import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.swing.*;

/** Today at a glance. The numbers and lists depend on the role and reload after every change. */
public class DashboardPage extends Page {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("EEE d", Locale.ENGLISH);

    private record Event(LocalDateTime time, String text) { }

    private final JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
    private final List<Runnable> reloaders = new ArrayList<>();

    public DashboardPage(MainFrame app) {
        super(app, "Overview", "Welcome, " + (app.user().getRole() == Role.DOCTOR
                ? app.context().doctorName(app.user().getDoctorId()) : app.user().getUsername()) + ".");
        cards.setOpaque(false);
        JPanel grid = new JPanel(new GridLayout(0, 2, 14, 14));
        grid.setOpaque(false);
        for (JPanel panel : panels()) grid.add(panel);
        JPanel content = new JPanel(new BorderLayout(0, 14));
        content.setOpaque(false);
        content.add(cards, BorderLayout.NORTH);
        content.add(grid, BorderLayout.CENTER);
        body(content);
    }

    private List<JPanel> panels() {
        return switch (user.getRole()) {
            case ADMINISTRATOR -> List.of(todaysAppointments(), appointmentChart(), lowStock(), activity());
            case RECEPTIONIST -> List.of(todaysAppointments(), waiting(), appointmentChart());
            case DOCTOR -> List.of(todaysAppointments(), waiting(), appointmentChart());
            case PHARMACIST -> List.of(pendingPrescriptions(), lowStock());
            case ACCOUNTANT -> List.of(revenueChart(), unpaid());
        };
    }

    @Override public void refresh() {
        cards.removeAll();
        for (JPanel card : metrics()) cards.add(card);
        cards.revalidate();
        reloaders.forEach(Runnable::run);
        repaint();
    }

    // ---------------- numbers ----------------

    private static String n(long value) { return String.valueOf(value); }

    private List<JPanel> metrics() {
        LocalDate today = LocalDate.now();
        return switch (user.getRole()) {
            case ADMINISTRATOR -> List.of(appointmentsToday(), queueNow(),
                    Ui.metric("Active doctors", n(c.doctorService.findAll().stream().filter(Doctor::isActive).count()),
                            c.patientService.search("").size() + " patients registered"),
                    Ui.metric("Revenue today", Fmt.money(c.billingService.getRevenueOn(today)),
                            Fmt.money(c.billingService.getOutstandingTotal()) + " outstanding"));
            case RECEPTIONIST -> List.of(appointmentsToday(), queueNow(), cancelled(),
                    Ui.metric("Patients", n(c.patientService.search("").size()), "registered"));
            case DOCTOR -> List.of(appointmentsToday(), queueNow(),
                    Ui.metric("Completed today", n(c.consultationService.countCompletedOn(today)), "consultations"),
                    cancelled());
            case PHARMACIST -> {
                List<InventoryRow> low = c.inventoryService.getLowStock();
                long out = low.stream().filter(r -> r.quantity() == 0).count();
                yield List.of(Ui.metric("Prescriptions to do", n(c.dispensingFacade.getPendingPrescriptions().size()), "pending or partly dispensed"),
                        Ui.metric("Low stock", n(low.size() - out), "at or below the reorder level"),
                        Ui.metric("Out of stock", n(out), "cannot be dispensed"),
                        Ui.metric("Medications", n(c.inventoryService.list("").size()), "in the catalogue"));
            }
            case ACCOUNTANT -> List.of(
                    Ui.metric("Revenue today", Fmt.money(c.billingService.getRevenueOn(today)), "payments received"),
                    Ui.metric("Outstanding", Fmt.money(c.billingService.getOutstandingTotal()), "on all open invoices"),
                    Ui.metric("Open invoices", n(c.billingService.getUnpaid().size()), "unpaid or partially paid"),
                    Ui.metric("Visits to invoice", n(c.billingService.getBillable().size()), "completed without an invoice"));
        };
    }

    private JPanel appointmentsToday() {
        List<Appointment> today = c.appointmentService.findByDate(LocalDate.now());
        long booked = today.stream().filter(a -> a.getStatus().equals("BOOKED")).count();
        return Ui.metric("Appointments today", n(today.stream().filter(Appointment::occupiesSlot).count()), booked + " not checked in yet");
    }

    private JPanel queueNow() {
        QueueSummary s = c.queueService.getSummary(user.getDoctorId());
        return Ui.metric("Waiting now", n(s.waiting()), "average wait " + s.averageWaitMinutes() + " min");
    }

    private JPanel cancelled() {
        LocalDate today = LocalDate.now();
        List<Appointment> week = c.appointmentService.find(today.minusDays(6), today, null, null, null);
        return Ui.metric("Cancelled, last 7 days", n(week.stream().filter(a -> a.getStatus().equals("CANCELLED")).count()),
                week.stream().filter(a -> a.getStatus().equals("NO_SHOW")).count() + " no-shows");
    }

    // ---------------- panels ----------------

    private JPanel todaysAppointments() {
        DataTable<Appointment> t = new DataTable<Appointment>(Appointment::getId)
                .column("Time", 75, a -> a.getDateTime().toLocalTime())
                .column("Patient", 140, a -> c.patientName(a.getPatientId()));
        if (!is(Role.DOCTOR)) t.column("Doctor", 130, a -> c.doctorName(a.getDoctorId()));
        t.badge("Status", 105, Appointment::getStatus).empty("No appointments today.").build("Today's appointments");
        reloaders.add(() -> t.setRows(c.appointmentService.findByDate(LocalDate.now())));
        return Ui.section("Today's appointments", t);
    }

    private JPanel waiting() {
        DataTable<QueueEntry> t = new DataTable<QueueEntry>(QueueEntry::getId)
                .column("Token", 60, QueueEntry::getTokenLabel)
                .column("Patient", 150, q -> c.patientName(q.getPatientId()))
                .badge("Priority", 80, QueueEntry::getPriorityLabel)
                .badge("Status", 110, QueueEntry::getStatus)
                .empty("The queue is empty.").build("Current queue");
        reloaders.add(() -> t.setRows(c.queueService.getTodayQueue().stream()
                .filter(q -> q.getStatus() != QueueStatus.COMPLETED && q.getStatus() != QueueStatus.SKIPPED).toList()));
        return Ui.section("Current queue", t);
    }

    private JPanel appointmentChart() {
        BarChart chart = new BarChart("Appointments per day", true, v -> String.valueOf((long) v));
        reloaders.add(() -> {
            LocalDate from = LocalDate.now();
            List<Appointment> week = c.appointmentService.find(from, from.plusDays(6), null, null, null);
            Map<String, Double> perDay = new LinkedHashMap<>();
            for (int i = 0; i < 7; i++) {
                LocalDate day = from.plusDays(i);
                perDay.put(day.format(SHORT_DAY), (double) week.stream().filter(Appointment::occupiesSlot)
                        .filter(a -> a.getDateTime().toLocalDate().equals(day)).count());
            }
            chart.setData(perDay);
        });
        return Ui.section("Appointments, next 7 days", chart);
    }

    private JPanel revenueChart() {
        BarChart chart = new BarChart("Payments received per day", false, Fmt::money);
        reloaders.add(() -> {
            LocalDate today = LocalDate.now();
            Map<String, Double> perDay = new LinkedHashMap<>();
            c.billingService.getRevenueByDay(today.minusDays(6), today, null).forEach((day, sum) -> perDay.put(day.format(SHORT_DAY), sum));
            chart.setData(perDay);
        });
        return Ui.section("Payments received, last 7 days (EGP)", chart);
    }

    private JPanel lowStock() {
        DataTable<InventoryRow> t = new DataTable<InventoryRow>(InventoryRow::medicationId)
                .column("Medication", 160, InventoryRow::name)
                .column("Quantity", 70, InventoryRow::quantity)
                .column("Reorder at", 75, InventoryRow::reorderLevel)
                .badge("Stock", 105, InventoryRow::status)
                .empty("Everything is in stock.").build("Low stock");
        reloaders.add(() -> t.setRows(c.inventoryService.getLowStock()));
        return Ui.section("Low stock", t);
    }

    private JPanel pendingPrescriptions() {
        DataTable<Prescription> t = new DataTable<Prescription>(Prescription::getId)
                .column("ID", 75, Prescription::getId)
                .column("Patient", 160, p -> c.patientName(p.getPatientId()))
                .badge("Status", 130, Prescription::getStatus)
                .empty("Nothing is waiting.").build("Prescriptions to do");
        reloaders.add(() -> t.setRows(c.dispensingFacade.getPendingPrescriptions()));
        return Ui.section("Prescriptions to do", t);
    }

    private JPanel unpaid() {
        DataTable<Invoice> t = new DataTable<Invoice>(Invoice::getId)
                .column("ID", 80, Invoice::getId)
                .column("Patient", 140, i -> c.patientName(i.getPatientId()))
                .column("Remaining", 100, Invoice::getRemaining)
                .badge("Status", 110, Invoice::getStatus)
                .empty("Every invoice is paid.").build("Open invoices");
        reloaders.add(() -> t.setRows(c.billingService.getUnpaid()));
        return Ui.section("Open invoices", t);
    }

    private JPanel activity() {
        DataTable<Event> t = new DataTable<Event>(e -> e)
                .column("When", 130, Event::time)
                .column("What happened", 260, Event::text)
                .empty("Nothing has happened yet.").build("Recent activity");
        reloaders.add(() -> {
            List<Event> events = new ArrayList<>();
            for (Appointment a : c.appointments.findAll())
                events.add(new Event(a.getCreatedAt(), (a.isWalkIn() ? "Walk-in: " : "Booked: ") + c.patientName(a.getPatientId())
                        + " with " + c.doctorName(a.getDoctorId())));
            for (Consultation x : c.consultations.findAll())
                if (x.getCompletedAt() != null) events.add(new Event(x.getCompletedAt(), "Visit completed: " + c.patientName(x.getPatientId())));
            for (Invoice i : c.invoices.findAll())
                for (Payment p : i.getPayments()) events.add(new Event(p.getPaidAt(), "Payment: " + Fmt.money(p.getAmount()) + " for " + i.getId()));
            t.setRows(events.stream().sorted(Comparator.comparing(Event::time).reversed()).limit(12).toList());
        });
        return Ui.section("Recent activity", t);
    }
}
