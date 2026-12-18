package gui;

import backend.appointment.Appointment;
import backend.consultation.Consultation;
import backend.hospital.Patient;
import backend.hospital.Role;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Patient records. A doctor sees only the patients who were booked with them. */
public class PatientsPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search;
    private final JComboBox<String> status = Ui.combo(List.of("Active", "Inactive"), t -> t, "All statuses");
    private final DataTable<Patient> table;

    public PatientsPage(MainFrame app, String name) {
        super(app, name, is(app, Role.DOCTOR) ? "Patients who were booked with you." : "Search, register and update patient records.");
        boolean desk = is(Role.RECEPTIONIST, Role.ADMINISTRATOR);
        search = searchField("Search by name, phone or ID");
        status.addActionListener(e -> refresh());
        table = new DataTable<Patient>(Patient::getId)
                .column("ID", 70, Patient::getId)
                .column("Name", 200, Patient::getName)
                .column("Phone", 110, Patient::getPhone)
                .column("Gender", 80, p -> Fmt.words(p.getGender()))
                .column("Age", 50, p -> p.getAge(LocalDate.now()))
                .badge("Status", 90, p -> p.isActive() ? "ACTIVE" : "INACTIVE")
                .filter(search, status)
                .empty("No patient matches.");
        if (desk) {
            table.action("Book appointment", Theme.Kind.SECONDARY, Patient::isActive, p -> {
                Appointment a = Dialogs.book(this, c, p, null, null);
                if (a != null) toast("Booked for " + Fmt.dateTime(a.getDateTime()));
            });
            table.action("Edit", Theme.Kind.SECONDARY, p -> true, this::edit);
        }
        table.action("History", Theme.Kind.SECONDARY, p -> true, this::history);
        if (desk) {
            table.action("Activate", Theme.Kind.SECONDARY, p -> !p.isActive(), p -> run(() -> {
                c.patientService.activate(p.getId());
                toast(p.getName() + " is active again");
            }));
            table.action("Deactivate", Theme.Kind.DANGER, Patient::isActive, p -> {
                if (Ui.confirm(this, "Deactivate patient", p.getName()
                        + " can no longer be booked until activated again. The records are kept.", "Deactivate"))
                    run(() -> c.patientService.deactivate(p.getId()));
            });
            table.onOpen(this::edit);
            headerButton("Register patient", Theme.Kind.PRIMARY, () -> {
                Patient p = Dialogs.patient(this, c, null);
                if (p != null) { table.select(p.getId()); toast(p.getName() + " registered as " + p.getId()); }
            });
        } else {
            table.onOpen(this::history);
        }
        body(table.build("Patients"));
    }

    private static boolean is(MainFrame app, Role role) { return app.user().getRole() == role; }

    private void edit(Patient p) { if (Dialogs.patient(this, c, p) != null) toast("Changes saved"); }

    @Override public void refresh() {
        List<Patient> found = c.patientService.search(search.getText());
        if (is(Role.DOCTOR)) {
            Set<String> own = c.appointmentService.findByDoctor(user.getDoctorId()).stream()
                    .map(Appointment::getPatientId).collect(Collectors.toSet());
            found = found.stream().filter(p -> own.contains(p.getId())).toList();
        }
        String wanted = Ui.chosen(status);
        table.setRows(found.stream().filter(p -> wanted == null || p.isActive() == wanted.equals("Active")).toList());
    }

    private void history(Patient p) {
        JTabbedPane tabs = new JTabbedPane();
        DataTable<Appointment> visits = new DataTable<Appointment>(Appointment::getId)
                .column("Date and time", 170, Appointment::getDateTime)
                .column("Doctor", 150, a -> c.doctorName(a.getDoctorId()))
                .column("Reason", 170, Appointment::getReason)
                .badge("Status", 100, Appointment::getStatus)
                .empty("No appointments.").build("Appointments");
        visits.setRows(c.appointmentService.findByPatient(p.getId()));
        tabs.addTab("Appointments", visits);
        if (is(Role.DOCTOR, Role.ADMINISTRATOR)) {
            DataTable<Consultation> clinical = new DataTable<Consultation>(Consultation::getId)
                    .column("Date", 170, Consultation::getCreatedAt)
                    .column("Doctor", 150, x -> c.doctorName(x.getDoctorId()))
                    .column("Diagnosis", 220, Consultation::getDiagnosis)
                    .badge("Status", 100, Consultation::getStatus)
                    .empty("No consultations.").build("Consultations");
            clinical.setRows(c.consultationService.getHistory(p.getId()));
            tabs.addTab("Consultations", clinical);
        }
        FormDialog f = new FormDialog(this, p.getName(), p.getId() + ", born " + Fmt.date(p.getDateOfBirth()) + ", "
                + p.getPhone() + ", emergency contact " + p.getEmergencyContact() + ", " + p.getAddress(), "Done", 760);
        tabs.setPreferredSize(new Dimension(680, 340));
        f.add(tabs);
        f.open();
    }
}
