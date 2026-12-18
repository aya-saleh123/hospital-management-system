package gui;

import backend.appointment.Appointment;
import backend.appointment.WorkingSchedule;
import backend.hospital.*;
import backend.queue.QueueEntry;
import backend.queue.QueuePriority;
import exceptions.ValidationException;

import javax.swing.*;
import java.awt.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.TextStyle;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** The forms that are opened from more than one screen. */
final class Dialogs {
    private Dialogs() { }

    private static final String NAME_HINT = "2 to 50 letters. Spaces, dots, hyphens and apostrophes are fine.";
    private static final String PHONE_HINT = "Exactly 11 digits, for example 01012345678.";

    /** One-element holder for a result created inside a lambda. */
    private static final class Result<T> { T value; }

    // ---------------- patients ----------------

    /** Registers a patient, or edits the given one. Returns the saved patient, or null if cancelled. */
    static Patient patient(Component owner, AppContext c, Patient existing) {
        boolean edit = existing != null;
        FormDialog f = new FormDialog(owner, edit ? "Edit patient" : "Register patient",
                edit ? existing.getId() : null, edit ? "Save changes" : "Register patient");
        JTextField name = f.text("Full name", NAME_HINT, edit ? existing.getName() : "", Validations::validateName);
        JTextField phone = f.text("Phone", PHONE_HINT, edit ? existing.getPhone() : "", Validations::validatePhone);
        JComboBox<Gender> gender = Ui.combo(List.of(Gender.values()), Fmt::words, "Choose");
        if (edit) gender.setSelectedItem(existing.getGender());
        f.add("Gender", gender, null).check(() -> require(gender, "Choose the patient's gender."));
        DatePicker birth = new DatePicker("Date of birth", edit ? existing.getDateOfBirth() : null);
        f.add("Date of birth", birth, "YYYY-MM-DD, or use the calendar.")
                .check(() -> Validations.validateDateOfBirth(birth.getDate()));
        JTextField address = f.text("Address", "5 to 100 characters.", edit ? existing.getAddress() : "", Validations::validateAddress);
        JTextField emergency = f.text("Emergency contact phone", "The phone of a relative or friend. " + PHONE_HINT,
                edit ? existing.getEmergencyContact() : "", Validations::validatePhone);
        Result<Patient> result = new Result<>();
        f.onSubmit(() -> {
            if (edit) {
                result.value = c.patientService.update(existing.getId(), p -> {
                    p.setName(name.getText());
                    p.setPhone(phone.getText());
                    p.setGender(Ui.chosen(gender));
                    p.setDateOfBirth(birth.getDate());
                    p.setAddress(address.getText());
                    p.setEmergencyContact(emergency.getText());
                });
            } else {
                result.value = c.patientService.register(new Patient.Builder().name(name.getText())
                        .phone(phone.getText()).gender(Ui.chosen(gender)).dateOfBirth(birth.getDate())
                        .address(address.getText()).emergencyContact(emergency.getText()));
            }
        });
        f.open();
        return result.value;
    }

    // ---------------- doctors ----------------

    /** The fields of a doctor profile, shared by registration and editing. */
    private static final class DoctorFields {
        final JTextField name, phone, specialty, fee, minutes;
        final JComboBox<Department> department;

        DoctorFields(FormDialog f, AppContext c, Doctor d, boolean canAddDepartment) {
            name = f.text("Full name", NAME_HINT, d == null ? "" : d.getName(), Validations::validateName);
            phone = f.text("Phone", PHONE_HINT, d == null ? "" : d.getPhone(), Validations::validatePhone);
            department = Ui.combo(departments(c), Department::getName, "Choose a department");
            if (d != null) c.departments.findById(d.getDepartmentId()).ifPresent(department::setSelectedItem);
            JComponent control = department;
            if (canAddDepartment) {
                control = new JPanel(new BorderLayout(6, 0));
                control.setOpaque(false);
                control.add(department, BorderLayout.CENTER);
                control.add(Ui.button("New department", Theme.Kind.SECONDARY, () -> {
                    Department created = department(f, c, null);
                    if (created != null) {
                        Ui.setItems(department, departments(c), true);
                        department.setSelectedItem(created);
                    }
                }), BorderLayout.EAST);
            }
            f.add("Department", control, null).check(() -> require(department, "Choose a department."));
            specialty = f.text("Specialty", "For example Cardiology.", d == null ? "" : d.getSpecialty(), Validations::validateName);
            fee = f.text("Consultation fee (EGP)", "More than 0, up to 99,999.99.", d == null ? "300" : plain(d.getConsultationFee()),
                    t -> Validations.validateFee(Fmt.parseMoney(t, "Fee")));
            minutes = f.text("Appointment length (minutes)", "15 to 60. The day is divided into slots of this length.",
                    d == null ? "30" : String.valueOf(d.getAppointmentMinutes()),
                    t -> Validations.validateMinutes(Fmt.parseInt(t, "Appointment length")));
        }
        double feeValue() { return Fmt.parseMoney(fee.getText(), "Fee"); }
        int minutesValue() { return Fmt.parseInt(minutes.getText(), "Appointment length"); }
        String departmentId() { return Ui.chosen(department).getId(); }
    }

    private static List<Department> departments(AppContext c) {
        return c.departmentService.findAll().stream().sorted(Comparator.comparing(Department::getName)).toList();
    }

    /** 300.0 -> "300", 99.5 -> "99.5" */
    static String plain(double number) {
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(number);
    }

    /** Creates the doctor's profile together with the login. Returns the new username, or null if cancelled. */
    static String registerDoctor(Component owner, AppContext c, boolean administrator) {
        FormDialog f = new FormDialog(owner, administrator ? "Register doctor" : "Create a doctor account",
                "This creates the doctor's profile and login together.", "Create account", 500);
        DoctorFields d = new DoctorFields(f, c, null, administrator);
        JTextField username = f.text("Username", "3 to 20 letters, digits or _.", "", t -> {
            Validations.validateUsername(t);
            if (c.users.findByUsername(t).isPresent()) throw new ValidationException("This username is already taken.");
        });
        FormDialog.PasswordField password = passwords(f);
        Result<String> result = new Result<>();
        f.onSubmit(() -> result.value = c.userService.registerDoctorAccount(username.getText().trim(), password.text(),
                d.name.getText(), d.phone.getText(), d.departmentId(), d.specialty.getText(), d.feeValue(),
                d.minutesValue(), c.doctorService).getUsername());
        f.open();
        return result.value;
    }

    static boolean editDoctor(Component owner, AppContext c, Doctor doctor) {
        FormDialog f = new FormDialog(owner, "Edit doctor", doctor.getId()
                + ". A new appointment length applies to new bookings; existing appointments keep theirs.", "Save changes", 500);
        DoctorFields d = new DoctorFields(f, c, doctor, true);
        f.onSubmit(() -> c.doctorService.update(doctor.getId(), copy -> {
            copy.setName(d.name.getText());
            copy.setPhone(d.phone.getText());
            copy.setDepartmentId(d.departmentId());
            copy.setSpecialty(d.specialty.getText());
            copy.setConsultationFee(d.feeValue());
            copy.setAppointmentMinutes(d.minutesValue());
        }));
        return f.open();
    }

    static Department department(Component owner, AppContext c, Department existing) {
        FormDialog f = new FormDialog(owner, existing == null ? "New department" : "Rename department", null,
                existing == null ? "Add department" : "Save name");
        JTextField name = f.text("Name", NAME_HINT, existing == null ? "" : existing.getName(), Validations::validateName);
        Result<Department> result = new Result<>();
        f.onSubmit(() -> {
            if (existing == null) result.value = c.departmentService.add(name.getText());
            else {
                c.departmentService.rename(existing.getId(), name.getText());
                result.value = c.departmentService.get(existing.getId());
            }
        });
        f.open();
        return result.value;
    }

    /** Password + confirmation. Returns the first field. */
    static FormDialog.PasswordField passwords(FormDialog f) {
        FormDialog.PasswordField password = f.password("Password", "At least 8 characters, no spaces.", Validations::validatePassword);
        f.password("Confirm password", null, t -> {
            if (!t.equals(password.text())) throw new ValidationException("The passwords are not the same.");
        });
        return password;
    }

    // ---------------- appointments ----------------

    /** Every argument after c is optional (null) and only pre-fills the form. */
    static Appointment book(Component owner, AppContext c, Patient patient, String doctorId, LocalDateTime time) {
        List<Doctor> doctors = activeDoctors(c);
        FormDialog f = new FormDialog(owner, "Book appointment", "Only times that are really free are offered.",
                "Book appointment", 540);
        PatientPicker who = new PatientPicker(c, patient);
        f.add("Patient", who, null).check(who::getPatient);

        JComboBox<String> mode = Ui.combo(List.of("A specific doctor", "Any doctor in a department"), t -> t, null);
        f.add("Book with", mode, null);
        JComboBox<Doctor> doctor = Ui.combo(doctors, Dialogs::describe, "Choose a doctor");
        FormDialog.Row doctorRow = f.add("Doctor", doctor, doctors.isEmpty() ? "There is no active doctor yet." : null)
                .check(() -> require(doctor, "Choose a doctor."));
        JComboBox<Department> department = Ui.combo(departments(c), Department::getName, "Choose a department");
        FormDialog.Row departmentRow = f.add("Department", department, "The first free doctor is assigned.")
                .check(() -> require(department, "Choose a department."));
        SlotPicker when = new SlotPicker();
        f.add("Date and time", when, null).check(when::getStart);
        JTextArea reason = f.area("Reason for visit", null, 2, Dialogs::requireReason);

        Runnable update = () -> {
            boolean byDoctor = mode.getSelectedIndex() == 0;
            doctorRow.setVisible(byDoctor);
            departmentRow.setVisible(!byDoctor);
            Doctor d = Ui.chosen(doctor);
            Department dep = Ui.chosen(department);
            if (byDoctor && d != null) {
                when.setSource(day -> c.appointmentService.getAvailableSlots(d.getId(), day), hours(c, d));
            } else if (!byDoctor && dep != null) {
                when.setSource(day -> c.appointmentService.getDepartmentSlots(dep.getId(), day), "");
            } else {
                when.setSource(day -> List.of(), byDoctor ? "Choose a doctor first." : "Choose a department first.");
            }
        };
        mode.addActionListener(e -> update.run());
        doctor.addActionListener(e -> update.run());
        department.addActionListener(e -> update.run());
        doctors.stream().filter(d -> d.getId().equals(doctorId)).findFirst().ifPresent(doctor::setSelectedItem);
        update.run();
        if (time != null) when.choose(time);

        Result<Appointment> result = new Result<>();
        f.onSubmit(() -> {
            boolean byDoctor = mode.getSelectedIndex() == 0;
            result.value = c.appointmentService.book(who.getPatient().getId(),
                    byDoctor ? Ui.chosen(doctor).getId() : null, byDoctor ? null : Ui.chosen(department).getId(),
                    when.getStart(), reason.getText());
        });
        f.open();
        return result.value;
    }

    static boolean reschedule(Component owner, AppContext c, Appointment a) {
        Doctor d = c.doctorService.get(a.getDoctorId());
        FormDialog f = new FormDialog(owner, "Reschedule appointment", c.patientName(a.getPatientId()) + " with "
                + d.getName() + ", now on " + Fmt.dateTime(a.getDateTime()) + ".", "Reschedule", 520);
        SlotPicker when = new SlotPicker();
        f.add("New date and time", when, null).check(when::getStart);
        when.setSource(day -> c.appointmentService.getAvailableSlots(d.getId(), day), hours(c, d));
        f.onSubmit(() -> c.appointmentService.reschedule(a.getId(), when.getStart()));
        return f.open();
    }

    /** A patient without a booking: books the current or next free slot and joins the queue. */
    static QueueEntry walkIn(Component owner, AppContext c) {
        FormDialog f = new FormDialog(owner, "Walk-in patient",
                "Takes the slot that is running now, or the next free one today, and adds the patient to the queue.",
                "Add to queue", 540);
        PatientPicker who = new PatientPicker(c, null);
        f.add("Patient", who, null).check(who::getPatient);
        List<Doctor> today = activeDoctors(c).stream().filter(d -> !c.scheduleService
                .findActive(d.getId(), LocalDate.now().getDayOfWeek()).isEmpty()).toList();
        JComboBox<Doctor> doctor = Ui.combo(today, Dialogs::describe, "Choose a doctor");
        f.add("Doctor", doctor, today.isEmpty() ? "No doctor has working hours today. Hours are set under Doctor Schedules."
                : "Only doctors who work today are listed.").check(() -> require(doctor, "Choose a doctor."));
        JComboBox<QueuePriority> priority = priorities();
        f.add("Priority", priority, null);
        JTextArea reason = f.area("Reason for visit", null, 2, Dialogs::requireReason);
        Result<QueueEntry> result = new Result<>();
        f.onSubmit(() -> result.value = c.visitService.walkIn(who.getPatient().getId(), Ui.chosen(doctor).getId(),
                reason.getText(), Ui.chosen(priority).getLevel()));
        f.open();
        return result.value;
    }

    /** appointment may be null: then today's booked appointments are offered. */
    static QueueEntry checkIn(Component owner, AppContext c, Appointment appointment) {
        FormDialog f = new FormDialog(owner, "Check in patient", appointment == null ? null : describe(c, appointment), "Check in");
        LocalDate now = LocalDate.now();
        List<Appointment> booked = appointment != null ? List.of(appointment)
                : c.appointmentService.find(now, now, null, null, "BOOKED");
        JComboBox<Appointment> which = Ui.combo(booked, a -> describe(c, a), appointment == null ? "Choose an appointment" : null);
        if (appointment == null) {
            f.add("Today's booked appointments", which, booked.isEmpty() ? "Nobody is booked for the rest of today." : null)
                    .check(() -> require(which, "Choose an appointment."));
        }
        JComboBox<QueuePriority> priority = priorities();
        f.add("Priority", priority, "Urgent patients are called first, then high, then normal.");
        Result<QueueEntry> result = new Result<>();
        f.onSubmit(() -> result.value = c.queueService.checkIn(Ui.chosen(which).getId(), Ui.chosen(priority).getLevel()));
        f.open();
        return result.value;
    }

    static JComboBox<QueuePriority> priorities() {
        return Ui.combo(Arrays.asList(QueuePriority.values()), QueuePriority::getLabel, null);
    }

    // ---------------- helpers ----------------

    static void require(JComboBox<?> box, String message) {
        if (box.getSelectedItem() == null) throw new ValidationException(message);
    }

    private static void requireReason(String text) {
        if (text.isBlank()) throw new ValidationException("Write the reason for the visit.");
    }

    static List<Doctor> activeDoctors(AppContext c) {
        return c.doctorService.findAll().stream().filter(Doctor::isActive)
                .sorted(Comparator.comparing(Doctor::getName)).toList();
    }

    static String describe(Doctor d) { return d.getName() + " (" + d.getSpecialty() + ")"; }

    private static String describe(AppContext c, Appointment a) {
        return Fmt.time(a.getDateTime()) + "  " + c.patientName(a.getPatientId()) + " with " + c.doctorName(a.getDoctorId());
    }

    /** "Works Mon 09:00-13:00 and 17:00-21:00; Tue 09:00-13:00." */
    static String hours(AppContext c, Doctor d) {
        String days = Arrays.stream(DayOfWeek.values()).map(day -> {
            List<WorkingSchedule> windows = c.scheduleService.findActive(d.getId(), day);
            return windows.isEmpty() ? null : day.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " "
                    + windows.stream().map(w -> Fmt.time(w.getStartTime()) + "-" + Fmt.time(w.getEndTime()))
                    .collect(Collectors.joining(" and "));
        }).filter(java.util.Objects::nonNull).collect(Collectors.joining("; "));
        return days.isEmpty()
                ? d.getName() + " has no working hours yet. The doctor (My Schedule) or an administrator (Doctor Schedules) can add them."
                : "Works " + days + ".";
    }
}
