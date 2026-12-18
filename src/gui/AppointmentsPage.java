package gui;

import backend.appointment.Appointment;
import backend.hospital.Doctor;
import backend.hospital.Patient;
import backend.queue.QueueEntry;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Booking, walk-ins and every later step of an appointment, as a list or as a week of one doctor. */
public class AppointmentsPage extends Page {
    private static final long serialVersionUID = 1L;

    private enum Period {
        UPCOMING("From today"), TODAY("Today"), WEEK("Next 7 days"), PAST("Past"), ALL("All dates");
        final String label;
        Period(String label) { this.label = label; }
    }

    private final JTextField search = searchField("Search patient");
    private final JComboBox<Period> period = Ui.combo(List.of(Period.values()), p -> p.label, null);
    private final JComboBox<Doctor> doctor;
    private final JComboBox<String> status = Ui.combo(
            List.of("BOOKED", "CHECKED_IN", "IN_PROGRESS", "COMPLETED", "CANCELLED", "NO_SHOW"), Fmt::words, "All statuses");
    private final DataTable<Appointment> table;
    private final WeekView week;
    private final JComboBox<Doctor> weekDoctor;
    private final JTabbedPane tabs = new JTabbedPane();

    public AppointmentsPage(MainFrame app) {
        super(app, "Appointments", "Book patients, take walk-ins and manage bookings.");
        List<Doctor> doctors = c.doctorService.findAll();
        doctor = Ui.combo(doctors, Doctor::getName, "All doctors");
        for (JComboBox<?> box : List.of(period, doctor, status)) box.addActionListener(e -> refresh());

        table = new DataTable<Appointment>(Appointment::getId)
                .column("ID", 80, Appointment::getId)
                .column("Date and time", 160, Appointment::getDateTime)
                .column("Patient", 150, a -> c.patientName(a.getPatientId()))
                .column("Doctor", 150, a -> c.doctorName(a.getDoctorId()))
                .column("Reason", 150, a -> (a.isWalkIn() ? "Walk-in: " : "") + a.getReason())
                .badge("Status", 110, Appointment::getStatus)
                .filter(search, period, doctor, status)
                .empty("No appointments match.");
        table.action("Check in", Theme.Kind.SECONDARY, a -> booked(a) && a.getDateTime().toLocalDate().equals(LocalDate.now()), this::checkIn);
        table.action("Reschedule", Theme.Kind.SECONDARY, AppointmentsPage::booked, this::reschedule);
        table.action("Mark no-show", Theme.Kind.SECONDARY,
                a -> booked(a) && !a.getDateTime().isAfter(LocalDateTime.now()), this::noShow);
        table.action("Cancel appointment", Theme.Kind.DANGER, AppointmentsPage::booked, this::cancel);

        weekDoctor = Ui.combo(doctors, Dialogs::describe, "Choose a doctor");
        if (doctors.size() == 1) weekDoctor.setSelectedIndex(1);
        week = new WeekView(c, time -> book(Ui.chosen(weekDoctor).getId(), time), this::openFromWeek);
        weekDoctor.addActionListener(e -> refresh());
        JPanel weekTab = new JPanel(new BorderLayout(0, 4));
        weekTab.setOpaque(false);
        weekTab.add(Ui.row(Ui.labelled("Doctor", weekDoctor)), BorderLayout.NORTH);
        weekTab.add(week, BorderLayout.CENTER);

        tabs.addTab("List", table.build("Appointments"));
        tabs.addTab("Week schedule", weekTab);
        body(tabs);

        headerButton("Clear missed bookings", Theme.Kind.SECONDARY, () -> {
            if (!Ui.confirm(this, "Clear missed bookings",
                    "Mark every booking whose time has fully passed as no-show?", "Mark as no-show")) return;
            toast(c.appointmentService.markMissedAppointmentsAsNoShow() + " marked as no-show");
        });
        headerButton("Walk-in", Theme.Kind.SECONDARY, () -> {
            QueueEntry q = Dialogs.walkIn(this, c);
            if (q != null) toast("Added to the queue. Token " + q.getTokenLabel());
        });
        headerButton("Book appointment", Theme.Kind.PRIMARY, () -> book(null, null));
    }

    private static boolean booked(Appointment a) { return a.getStatus().equals("BOOKED"); }

    private void book(String doctorId, LocalDateTime time) {
        Appointment a = Dialogs.book(this, c, null, doctorId, time);
        if (a != null) {
            table.select(a.getId());
            toast("Booked with " + c.doctorName(a.getDoctorId()) + " on " + Fmt.dateTime(a.getDateTime()));
        }
    }

    private void checkIn(Appointment a) {
        QueueEntry q = Dialogs.checkIn(this, c, a);
        if (q != null) toast(c.patientName(a.getPatientId()) + " checked in. Token " + q.getTokenLabel());
    }

    private void reschedule(Appointment a) { if (Dialogs.reschedule(this, c, a)) toast("Appointment moved"); }

    private void noShow(Appointment a) {
        if (Ui.confirm(this, "Mark no-show", c.patientName(a.getPatientId()) + " did not come at "
                + Fmt.dateTime(a.getDateTime()) + "? This cannot be undone.", "Mark no-show"))
            run(() -> c.appointmentService.markNoShow(a.getId()));
    }

    private void cancel(Appointment a) {
        if (Ui.confirm(this, "Cancel appointment", "Cancel the appointment of " + c.patientName(a.getPatientId()) + " on "
                + Fmt.dateTime(a.getDateTime()) + "? The time becomes free. This cannot be undone.", "Cancel appointment"))
            run(() -> { c.appointmentService.cancel(a.getId()); toast("Appointment cancelled"); });
    }

    private void openFromWeek(Appointment a) {
        period.setSelectedItem(Period.ALL);
        doctor.setSelectedIndex(0);
        status.setSelectedIndex(0);
        search.setText("");
        table.select(a.getId());
        tabs.setSelectedIndex(0);
    }

    @Override public void refresh() {
        LocalDate today = LocalDate.now();
        Period p = Ui.chosen(period);
        LocalDate from = p == Period.ALL || p == Period.PAST ? null : today;
        LocalDate to = switch (p) {
            case TODAY -> today;
            case WEEK -> today.plusDays(6);
            case PAST -> today.minusDays(1);
            default -> null;
        };
        Doctor d = Ui.chosen(doctor);
        List<Appointment> found = c.appointmentService.find(from, to, d == null ? null : d.getId(), null, Ui.chosen(status));
        if (!search.getText().isBlank()) {
            Set<String> ids = c.patientService.search(search.getText()).stream().map(Patient::getId).collect(Collectors.toSet());
            found = found.stream().filter(a -> ids.contains(a.getPatientId())).toList();
        }
        table.setRows(found);
        Doctor w = Ui.chosen(weekDoctor);
        week.show(w == null ? null : w.getId());
    }
}
