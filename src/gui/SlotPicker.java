package gui;

import backend.appointment.TimeSlot;
import exceptions.ValidationException;

import javax.swing.*;
import java.awt.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Chooses a day and one of the FREE slots of that day. The time is never typed, so it always matches
 * the doctor's slot grid and working hours.
 */
public class SlotPicker extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final int DAYS_TO_SEARCH = 60;

    private final DatePicker day = new DatePicker("Date", LocalDate.now());
    private final JComboBox<TimeSlot> slots = Ui.combo(List.of(), s -> Fmt.time(s.start()) + " to " + Fmt.time(s.end()), "Choose a time");
    private final JTextArea info = Ui.paragraph("", 12, Theme.MUTED);
    private transient Function<LocalDate, List<TimeSlot>> source = d -> List.of();
    private String hours = "";

    public SlotPicker() {
        super(new BorderLayout());
        setOpaque(false);
        slots.getAccessibleContext().setAccessibleName("Time");
        JPanel line = new JPanel(new GridLayout(1, 2, 10, 0));
        line.setOpaque(false);
        line.add(day);
        line.add(slots);
        JPanel next = new JPanel(new BorderLayout());
        next.setOpaque(false);
        next.add(Ui.button("Find the next free day", Theme.Kind.SECONDARY, () -> {
            LocalDate shown = day.getDateOrNull();
            jumpToFreeDay(shown == null ? LocalDate.now() : shown.plusDays(1));
        }), BorderLayout.WEST);
        add(Ui.stack(8, line, info, next), BorderLayout.CENTER);
        day.onChange(this::refill);
    }

    /** source = the free slots of a day; hoursText tells the user when the doctor works at all. */
    public void setSource(Function<LocalDate, List<TimeSlot>> source, String hoursText) {
        this.source = source;
        this.hours = hoursText;
        LocalDate shown = day.getDateOrNull();
        if (shown == null || source.apply(shown).isEmpty()) jumpToFreeDay(LocalDate.now());
        refill();
    }

    public void choose(LocalDateTime start) {
        day.setDate(start.toLocalDate());
        refill();
        for (int i = 0; i < slots.getItemCount(); i++) {
            TimeSlot s = slots.getItemAt(i);
            if (s != null && s.start().equals(start)) slots.setSelectedIndex(i);
        }
    }

    public LocalDateTime getStart() {
        day.getDate();                                              // explains a mistyped date
        TimeSlot slot = Ui.chosen(slots);
        if (slot == null) throw new ValidationException("Choose one of the free times.");
        return slot.start();
    }

    private void jumpToFreeDay(LocalDate from) {
        Optional<LocalDate> free = from.datesUntil(from.plusDays(DAYS_TO_SEARCH))
                .filter(d -> !source.apply(d).isEmpty()).findFirst();
        if (free.isPresent()) day.setDate(free.get());
        else info.setText("No free time in the " + DAYS_TO_SEARCH + " days from " + Fmt.date(from) + ". " + hours);
    }

    private void refill() {
        LocalDate date = day.getDateOrNull();
        List<TimeSlot> free = date == null ? List.of() : source.apply(date);
        slots.setSelectedIndex(-1);
        Ui.setItems(slots, free, true);
        slots.setEnabled(!free.isEmpty());
        String name = date == null ? "" : Fmt.date(date);
        info.setText((free.isEmpty() ? "No free time on " + name + ". "
                : free.size() + (free.size() == 1 ? " free time on " : " free times on ") + name + ". ") + hours);
        revalidate();
    }
}
