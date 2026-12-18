package gui;

import backend.appointment.Appointment;
import backend.appointment.TimeSlot;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Consumer;

/** Seven days of one doctor: every slot, free or taken. Double-click acts on a slot. */
public class WeekView extends JPanel {
    private static final long serialVersionUID = 1L;
    private static final DateTimeFormatter HEAD = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final transient AppContext c;
    private final JLabel range = Ui.label("", 13, true, Theme.NAVY);
    private final JLabel note = Ui.muted(" ");
    private LocalDate from = LocalDate.now();
    private String doctorId;
    private transient List<LocalTime> times = List.of();
    private transient List<Map<LocalTime, TimeSlot>> days = List.of();

    private final AbstractTableModel model = new AbstractTableModel() {
        private static final long serialVersionUID = 1L;
        @Override public int getRowCount() { return times.size(); }
        @Override public int getColumnCount() { return 8; }
        @Override public String getColumnName(int col) { return col == 0 ? "Time" : from.plusDays(col - 1L).format(HEAD); }
        @Override public Object getValueAt(int r, int col) {
            return col == 0 ? Fmt.time(times.get(r)) : days.get(col - 1).get(times.get(r));
        }
    };
    private final JTable table = new JTable(model);

    /** onFree / onTaken may be null when the user is not allowed to do anything with a slot. */
    public WeekView(AppContext context, Consumer<LocalDateTime> onFree, Consumer<Appointment> onTaken) {
        super(new BorderLayout(0, 8));
        this.c = context;
        setOpaque(false);
        add(Ui.row(Ui.button("Previous 7 days", Theme.Kind.SECONDARY, () -> move(from.minusDays(7))),
                Ui.button("Today", Theme.Kind.SECONDARY, () -> move(LocalDate.now())),
                Ui.button("Next 7 days", Theme.Kind.SECONDARY, () -> move(from.plusDays(7))), range), BorderLayout.NORTH);
        table.setRowHeight(32);
        table.setFillsViewportHeight(true);
        table.setCellSelectionEnabled(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.setDefaultRenderer(Object.class, new SlotRenderer());
        table.getAccessibleContext().setAccessibleName("Week schedule");
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int r = table.rowAtPoint(e.getPoint()), col = table.columnAtPoint(e.getPoint());
                if (e.getClickCount() != 2 || r < 0 || col < 1) return;
                TimeSlot slot = (TimeSlot) table.getValueAt(r, col);
                if (slot == null) return;
                if (slot.isOccupied()) { if (onTaken != null) onTaken.accept(slot.appointment()); }
                else if (onFree != null && slot.start().isAfter(LocalDateTime.now())) onFree.accept(slot.start());
            }
        });
        add(Ui.scroll(table), BorderLayout.CENTER);
        add(note, BorderLayout.SOUTH);
    }

    public void show(String doctor) {
        doctorId = doctor;
        reload();
    }

    private void move(LocalDate start) { from = start; reload(); }

    private void reload() {
        range.setText(Fmt.date(from) + " to " + Fmt.date(from.plusDays(6)));
        TreeSet<LocalTime> all = new TreeSet<>();
        List<Map<LocalTime, TimeSlot>> loaded = new ArrayList<>();
        int taken = 0;
        for (int i = 0; i < 7; i++) {
            Map<LocalTime, TimeSlot> day = new HashMap<>();
            if (doctorId != null) {
                for (TimeSlot s : c.appointmentService.getDaySchedule(doctorId, from.plusDays(i))) {
                    day.put(s.start().toLocalTime(), s);
                    if (s.isOccupied()) taken++;
                }
            }
            all.addAll(day.keySet());
            loaded.add(day);
        }
        times = List.copyOf(all);
        days = loaded;
        model.fireTableStructureChanged();
        table.getColumnModel().getColumn(0).setMaxWidth(70);
        note.setText(doctorId == null ? "Choose a doctor to see the week."
                : times.isEmpty() ? "No working hours in these 7 days."
                : taken + " taken. Double-click a free time to book it, or an appointment to open it.");
    }

    private final class SlotRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        SlotRenderer() { putClientProperty("html.disable", Boolean.TRUE); }

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, "", selected, false, row, col);
            setBorder(new EmptyBorder(0, 8, 0, 8));
            setToolTipText(null);
            Color back = Theme.BG, ink = Theme.MUTED;
            if (col == 0) {
                setText(String.valueOf(value));
                ink = Theme.NAVY;
            } else if (value instanceof TimeSlot slot) {
                if (slot.isOccupied()) {
                    DataTable.Badge badge = DataTable.Badge.of(slot.appointment().getStatus());
                    back = badge.back();
                    ink = badge.ink();
                    setText(c.patientName(slot.appointment().getPatientId()));
                    setToolTipText(getText() + ", " + badge.text() + ", " + slot.appointment().getReason());
                } else {
                    setText(slot.start().isAfter(LocalDateTime.now()) ? "Free" : "Passed");
                }
            } else {
                back = Theme.TINT;            // the doctor does not work at this time
            }
            setForeground(selected ? Theme.NAVY : ink);
            setBackground(selected ? Theme.PEACH : back);
            return this;
        }
    }
}
