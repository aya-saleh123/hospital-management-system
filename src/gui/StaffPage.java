package gui;

import backend.hospital.Department;
import backend.hospital.Doctor;
import backend.hospital.Validations;

import javax.swing.*;
import java.util.List;

/** Doctors and departments, each in a tab of its own. Administrator only. */
public class StaffPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search doctor");
    private final JComboBox<Department> department;
    private final DataTable<Doctor> doctors;
    private final DataTable<Department> departments;

    public StaffPage(MainFrame app) {
        super(app, "Doctors & Departments", "Doctor profiles, logins and the departments they belong to.");
        department = Ui.combo(c.departmentService.findAll(), Department::getName, "All departments");
        department.addActionListener(e -> refresh());
        doctors = new DataTable<Doctor>(Doctor::getId)
                .column("ID", 70, Doctor::getId)
                .column("Name", 160, Doctor::getName)
                .column("Department", 130, d -> c.departmentName(d.getDepartmentId()))
                .column("Specialty", 120, Doctor::getSpecialty)
                .column("Fee", 100, Doctor::getConsultationFee)
                .column("Minutes", 65, Doctor::getAppointmentMinutes)
                .column("Login", 60, d -> c.userService.hasLogin(d.getId()) ? "Yes" : "No")
                .badge("Status", 90, d -> d.isActive() ? "ACTIVE" : "INACTIVE")
                .filter(search, department)
                .empty("No doctor matches.")
                .onOpen(this::edit);
        doctors.action("Edit", Theme.Kind.SECONDARY, d -> true, this::edit);
        doctors.action("Working hours", Theme.Kind.SECONDARY, Doctor::isActive, d -> openSchedule(d.getId()));
        doctors.action("Create login", Theme.Kind.SECONDARY, d -> !c.userService.hasLogin(d.getId()), this::createLogin);
        doctors.action("Activate", Theme.Kind.SECONDARY, d -> !d.isActive(), d -> run(() -> c.doctorService.activate(d.getId())));
        doctors.action("Deactivate", Theme.Kind.DANGER, Doctor::isActive, d -> {
            if (Ui.confirm(this, "Deactivate doctor", d.getName() + " can no longer be booked or start consultations. "
                    + "Existing bookings are kept, so reschedule or cancel them.", "Deactivate"))
                run(() -> c.doctorService.deactivate(d.getId()));
        });
        departments = new DataTable<Department>(Department::getId)
                .column("ID", 90, Department::getId)
                .column("Name", 260, Department::getName)
                .column("Doctors", 90, d -> c.doctorService.findByDepartment(d.getId()).size())
                .empty("No departments yet.")
                .onOpen(d -> Dialogs.department(this, c, d));
        departments.action("Rename", Theme.Kind.SECONDARY, d -> true, d -> Dialogs.department(this, c, d));
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Doctors", doctors.build("Doctors"));
        tabs.addTab("Departments", departments.build("Departments"));
        body(tabs);
        headerButton("New department", Theme.Kind.SECONDARY, () -> {
            if (Dialogs.department(this, c, null) != null) { tabs.setSelectedIndex(1); toast("Department added"); }
        });
        headerButton("Register doctor", Theme.Kind.PRIMARY, () -> registerDoctor(this));
    }

    private void openSchedule(String doctorId) { app.open(new SchedulePage(app, "Doctor Schedules").forDoctor(doctorId), "Doctor Schedules"); }

    /** A new doctor cannot be booked without working hours, so that is the next screen. */
    static void registerDoctor(Page from) {
        String username = Dialogs.registerDoctor(from, from.c, true);
        if (username == null) return;
        String id = from.c.users.findByUsername(username).orElseThrow().getDoctorId();
        from.app.open(new SchedulePage(from.app, "Doctor Schedules").forDoctor(id), "Doctor Schedules");
        Ui.toast(from.app.getContentPane(), "Doctor registered. Add working hours so patients can be booked.");
    }

    private void edit(Doctor d) { if (Dialogs.editDoctor(this, c, d)) toast("Changes saved"); }

    private void createLogin(Doctor d) {
        FormDialog f = new FormDialog(this, "Create login", d.getName(), "Create login");
        JTextField username = f.text("Username", "3 to 20 letters, digits or _.", "", Validations::validateUsername);
        FormDialog.PasswordField password = Dialogs.passwords(f);
        f.onSubmit(() -> c.userService.createDoctorLogin(d.getId(), username.getText().trim(), password.text(), c.doctorService));
        if (f.open()) toast("Login created");
    }

    @Override public void refresh() {
        String text = search.getText().trim().toLowerCase();
        List<Department> all = c.departmentService.findAll();
        Ui.setItems(department, all, true);
        Department wanted = Ui.chosen(department);
        doctors.setRows(c.doctorService.findAll().stream()
                .filter(d -> wanted == null || d.getDepartmentId().equals(wanted.getId()))
                .filter(d -> d.getName().toLowerCase().contains(text) || d.getSpecialty().toLowerCase().contains(text)).toList());
        departments.setRows(all);
    }
}
