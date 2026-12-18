package gui;

import backend.appointment.WorkingSchedule;
import backend.hospital.Doctor;
import backend.hospital.Role;
import exceptions.HospitalExceptions;
import exceptions.ValidationException;

import javax.swing.*;
import java.awt.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Working hours. A doctor manages their own; an administrator can manage everybody's. */
public class SchedulePage extends Page {
    private static final long serialVersionUID = 1L;

    private final JComboBox<Doctor> doctor;
    private final DataTable<WorkingSchedule> table;
    private final WeekView week;
    private final JButton add;

    public SchedulePage(MainFrame app, String name) {
        super(app, name, "A day can have several windows, for example a morning and an evening clinic.");
        doctor = Ui.combo(Dialogs.activeDoctors(c), Dialogs::describe, "Choose a doctor");
        doctor.addActionListener(e -> refresh());
        table = new DataTable<WorkingSchedule>(WorkingSchedule::getId)
                .column("Day", 110, w -> w.getDay().getValue() + ". " + dayName(w.getDay()))
                .column("Start", 70, WorkingSchedule::getStartTime)
                .column("End", 70, WorkingSchedule::getEndTime)
                .badge("Status", 90, w -> w.isActive() ? "ACTIVE" : "INACTIVE")
                .empty("No working hours yet, so patients cannot be booked.");
        if (is(Role.ADMINISTRATOR)) table.filter(Ui.labelled("Doctor", doctor));
        table.action("Change hours", Theme.Kind.SECONDARY, w -> true, this::edit);
        table.action("Activate", Theme.Kind.SECONDARY, w -> !w.isActive(), w -> run(() -> c.scheduleService.activate(w.getId())));
        table.action("Pause", Theme.Kind.SECONDARY, WorkingSchedule::isActive, w -> run(() -> c.scheduleService.deactivate(w.getId())));
        table.action("Remove", Theme.Kind.DANGER, w -> true, w -> {
            if (Ui.confirm(this, "Remove working hours", "Remove " + dayName(w.getDay()) + " " + Fmt.time(w.getStartTime())
                    + " to " + Fmt.time(w.getEndTime()) + "?", "Remove")) run(() -> c.scheduleService.delete(w.getId()));
        });
        table.onOpen(this::edit);
        week = new WeekView(c, null, null);
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Working hours", table.build("Working hours"));
        tabs.addTab("Appointments of the week", week);
        body(tabs);
        add = headerButton("Add working hours", Theme.Kind.PRIMARY, this::addHours);
    }

    /** Used after a doctor was registered, so the next step is already prepared. */
    SchedulePage forDoctor(String id) {
        for (int i = 0; i < doctor.getItemCount(); i++) {
            Doctor d = doctor.getItemAt(i);
            if (d != null && d.getId().equals(id)) doctor.setSelectedIndex(i);
        }
        return this;
    }

    private String doctorId() {
        if (is(Role.DOCTOR)) return user.getDoctorId();
        Doctor d = Ui.chosen(doctor);
        return d == null ? null : d.getId();
    }

    static String dayName(DayOfWeek day) { return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH); }

    /** Quarter hours to choose from; any other time can be typed. */
    private static JComboBox<String> timeBox(LocalTime value) {
        List<String> times = new ArrayList<>();
        for (int minute = 0; minute < 24 * 60; minute += 15) times.add(Fmt.time(LocalTime.of(minute / 60, minute % 60)));
        JComboBox<String> box = Ui.combo(times, t -> t, null);
        box.setEditable(true);
        box.setSelectedItem(Fmt.time(value));
        return box;
    }

    private static LocalTime time(JComboBox<String> box, String label) {
        return Fmt.parseTime(String.valueOf(box.getEditor().getItem()), label);
    }

    private static void checkEnd(JComboBox<String> start, JComboBox<String> end) {
        LocalTime last = time(end, "End"), first;
        try {
            first = time(start, "Start");
        } catch (ValidationException e) {
            return;                                     // already reported under the start field
        }
        if (!last.isAfter(first)) throw new ValidationException("The end must be after the start.");
    }

    /** What is currently typed in a date picker (empty if nothing). */
    private static String typedText(DatePicker picker) {
        for (Component part : picker.getComponents()) {
            if (part instanceof JTextField field) return field.getText();
        }
        return "";
    }

    private void addHours() {
        String id = doctorId();
        FormDialog f = new FormDialog(this, "Add working hours", c.doctorName(id), "Add hours");
        Map<DayOfWeek, JCheckBox> days = new EnumMap<>(DayOfWeek.class);
        JPanel boxes = new JPanel(new GridLayout(0, 3, 4, 4));
        boxes.setOpaque(false);
        for (DayOfWeek day : DayOfWeek.values()) {
            JCheckBox box = new JCheckBox(dayName(day));
            box.setOpaque(false);
            days.put(day, box);
            boxes.add(box);
        }
        // Working hours repeat every week, so a date simply ticks the weekday it falls on.
        DatePicker date = new DatePicker("Date", null);
        date.onChange(() -> {
            LocalDate picked = date.getDateOrNull();
            if (picked != null) days.get(picked.getDayOfWeek()).setSelected(true);
        });
        f.add("Date (optional)", date, "Type YYYY-MM-DD or use the calendar. Hours repeat weekly, so this ticks that weekday below.")
                .check(() -> {
                    if (!typedText(date).isBlank()) date.getDate();
                });
        f.add("Days", boxes, null).check(() -> {
            if (days.values().stream().noneMatch(JCheckBox::isSelected)) throw new ValidationException("Choose at least one day.");
        });
        JComboBox<String> start = timeBox(LocalTime.of(9, 0)), end = timeBox(LocalTime.of(17, 0));
        f.add("Start", start, "24-hour clock, for example 09:00.").check(() -> time(start, "Start"));
        f.add("End", end, "An appointment must finish by this time.").check(() -> {
            checkEnd(start, end);
        });
        f.onSubmit(() -> {
            StringBuilder refused = new StringBuilder();
            for (Map.Entry<DayOfWeek, JCheckBox> day : days.entrySet()) {
                if (!day.getValue().isSelected()) continue;
                try {
                    c.scheduleService.addSchedule(id, day.getKey(), time(start, "Start"), time(end, "End"));
                    day.getValue().setSelected(false);          // saved: a second try must not add it again
                } catch (HospitalExceptions e) {
                    refused.append(dayName(day.getKey())).append(": ").append(e.getMessage()).append('\n');
                }
            }
            if (!refused.isEmpty()) throw new ValidationException("These days were not added:\n" + refused.toString().trim());
        });
        if (f.open()) toast("Working hours added");
    }

    private void edit(WorkingSchedule w) {
        FormDialog f = new FormDialog(this, "Change hours", dayName(w.getDay()) + ", " + c.doctorName(w.getDoctorId()), "Save hours");
        JComboBox<String> start = timeBox(w.getStartTime()), end = timeBox(w.getEndTime());
        f.add("Start", start, "24-hour clock, for example 09:00.").check(() -> time(start, "Start"));
        f.add("End", end, "An appointment must finish by this time.").check(() -> {
            checkEnd(start, end);
        });
        f.onSubmit(() -> c.scheduleService.updateHours(w.getId(), time(start, "Start"), time(end, "End")));
        if (f.open()) toast("Hours changed");
    }

    @Override public void refresh() {
        String id = doctorId();
        add.setEnabled(id != null);
        table.empty(id == null ? "Choose a doctor to see the working hours." : "No working hours yet, so patients cannot be booked.");
        table.setRows(id == null ? List.of() : c.scheduleService.getForDoctor(id));
        week.show(id);
    }
}