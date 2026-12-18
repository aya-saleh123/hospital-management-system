package gui;

import backend.appointment.Appointment;
import backend.billing.Invoice;
import backend.hospital.Doctor;
import backend.hospital.Role;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Money and appointments of a chosen period, for one doctor or for everybody. */
public class ReportsPage extends Page {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final int DAYS_AS_DAYS = 62, MAX_DAYS = 3660;

    private record DoctorRow(Doctor doctor, int appointments, int completed, int cancelled, int noShow, double billed, double received) { }

    private final JComboBox<String> period = Ui.combo(List.of("Last 7 days", "Last 30 days", "This month", "Today"), t -> t, "Custom dates");
    private final DatePicker from = new DatePicker("From", LocalDate.now().minusDays(29));
    private final DatePicker to = new DatePicker("To", LocalDate.now());
    private final JComboBox<Doctor> doctor;
    private final JLabel problem = Ui.label(" ", 12, false, Theme.DANGER);
    private final JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
    private final BarChart chart = new BarChart("Payments received", false, Fmt::money);
    private final DataTable<Invoice> invoices;
    private final DataTable<DoctorRow> byDoctor;
    private boolean settingDates;

    public ReportsPage(MainFrame app) {
        super(app, "Reports", "Choose a period and, if you like, one doctor.");
        doctor = Ui.combo(c.doctorService.findAll(), Doctor::getName, "All doctors");
        period.setSelectedIndex(2);
        period.addActionListener(e -> applyPeriod());
        doctor.addActionListener(e -> refresh());
        from.onChange(this::customDates);
        to.onChange(this::customDates);
        cards.setOpaque(false);

        invoices = new DataTable<Invoice>(Invoice::getId)
                .column("ID", 80, Invoice::getId)
                .column("Created", 160, Invoice::getCreatedAt)
                .column("Patient", 160, i -> c.patientName(i.getPatientId()))
                .column("Total", 100, Invoice::getTotal)
                .column("Paid", 100, Invoice::getPaidAmount)
                .column("Remaining", 100, Invoice::getRemaining)
                .badge("Status", 110, Invoice::getStatus)
                .empty("No invoices in this period.").build("Invoices");
        byDoctor = new DataTable<DoctorRow>(r -> r.doctor().getId()).column("Doctor", 170, r -> r.doctor().getName());
        if (is(Role.ADMINISTRATOR)) {
            byDoctor.column("Appointments", 90, DoctorRow::appointments).column("Completed", 80, DoctorRow::completed)
                    .column("Cancelled", 80, DoctorRow::cancelled).column("No-show", 70, DoctorRow::noShow);
        }
        byDoctor.column("Billed", 110, DoctorRow::billed).column("Received", 110, DoctorRow::received)
                .empty("No doctors yet.").build("Totals per doctor");

        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Payments per day", chart);
        tabs.addTab("Invoices", invoices);
        tabs.addTab("Per doctor", byDoctor);
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        content.add(Ui.stack(4, Ui.row(period, Ui.labelled("From", from), Ui.labelled("to", to), doctor), problem, cards), BorderLayout.NORTH);
        content.add(tabs, BorderLayout.CENTER);
        body(content);
    }

    private void applyPeriod() {
        LocalDate today = LocalDate.now();
        LocalDate start = switch (period.getSelectedIndex()) {
            case 1 -> today.minusDays(6);
            case 2 -> today.minusDays(29);
            case 3 -> today.withDayOfMonth(1);
            case 4 -> today;
            default -> null;
        };
        if (start == null) return;
        settingDates = true;
        from.setDate(start);
        to.setDate(today);
        settingDates = false;
        refresh();
    }

    private void customDates() {
        if (settingDates) return;
        period.setSelectedIndex(0);
        refresh();
    }

    @Override public void refresh() {
        LocalDate start = from.getDateOrNull(), end = to.getDateOrNull();
        String wrong = start == null || end == null ? "Write both dates as YYYY-MM-DD."
                : end.isBefore(start) ? "The end date is before the start date."
                : start.plusDays(MAX_DAYS).isBefore(end) ? "Choose a period of at most 10 years." : null;
        problem.setText(wrong == null ? " " : wrong + " The numbers below are from the last valid period.");
        if (wrong != null) return;

        Doctor d = Ui.chosen(doctor);
        String id = d == null ? null : d.getId();
        List<Invoice> found = c.billingService.findInvoices(start, end, id);
        Map<LocalDate, Double> received = c.billingService.getRevenueByDay(start, end, id);
        invoices.setRows(found);

        boolean daily = !start.plusDays(DAYS_AS_DAYS).isBefore(end);
        Map<String, Double> columns = new LinkedHashMap<>();
        received.forEach((day, sum) -> columns.merge(daily ? day.format(DAY) : YearMonth.from(day).format(MONTH), sum, Double::sum));
        chart.setData(columns);

        cards.removeAll();
        cards.add(Ui.metric("Received", Fmt.money(received.values().stream().mapToDouble(v -> v).sum()), "payments in this period"));
        cards.add(Ui.metric("Billed", Fmt.money(found.stream().mapToDouble(Invoice::getTotal).sum()), "after discounts"));
        cards.add(Ui.metric("Still to pay", Fmt.money(found.stream().mapToDouble(Invoice::getRemaining).sum()), "of these invoices"));
        cards.add(Ui.metric("Invoices", String.valueOf(found.size()), "created in this period"));
        cards.revalidate();

        byDoctor.setRows(c.doctorService.findAll().stream().filter(x -> id == null || id.equals(x.getId())).map(x -> {
            List<Appointment> visits = is(Role.ADMINISTRATOR) ? c.appointmentService.find(start, end, x.getId(), null, null) : List.of();
            return new DoctorRow(x, visits.size(), count(visits, "COMPLETED"), count(visits, "CANCELLED"), count(visits, "NO_SHOW"),
                    c.billingService.findInvoices(start, end, x.getId()).stream().mapToDouble(Invoice::getTotal).sum(),
                    c.billingService.getRevenueByDay(start, end, x.getId()).values().stream().mapToDouble(v -> v).sum());
        }).toList());
        repaint();
    }

    private static int count(List<Appointment> list, String status) {
        return (int) list.stream().filter(a -> a.getStatus().equals(status)).count();
    }
}
