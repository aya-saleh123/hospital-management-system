package gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** A date field: type YYYY-MM-DD or pick the day from a calendar. */
public class DatePicker extends JPanel {
    private static final long serialVersionUID = 1L;

    private final JTextField field = new JTextField(10);
    private final String label;
    private Runnable onChange = () -> { };
    private LocalDate last;

    public DatePicker(String label, LocalDate initial) {
        super(new BorderLayout(6, 0));
        this.label = label;
        setOpaque(false);
        field.setText(initial == null ? "" : initial.toString());
        field.setToolTipText("YYYY-MM-DD");
        field.getAccessibleContext().setAccessibleName(label);
        last = initial;
        JButton calendar = Ui.button("Calendar", Theme.Kind.SECONDARY, this::showCalendar);
        calendar.getAccessibleContext().setAccessibleName("Choose " + label + " from a calendar");
        add(field, BorderLayout.CENTER);
        add(calendar, BorderLayout.EAST);
        Ui.onTextChange(field, () -> {
            LocalDate now = getDateOrNull();
            if (now != null && !now.equals(last)) { last = now; onChange.run(); }
        });
    }

    public void onChange(Runnable action) { onChange = action; }

    public LocalDate getDate() { return Fmt.parseDate(field.getText(), label); }

    public LocalDate getDateOrNull() {
        try { return getDate(); } catch (RuntimeException e) { return null; }
    }

    public void setDate(LocalDate date) { if (!date.equals(getDateOrNull())) field.setText(date.toString()); }

    @Override public boolean requestFocusInWindow() { return field.requestFocusInWindow(); }

    @Override public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        for (Component c : getComponents()) c.setEnabled(enabled);
    }

    private void showCalendar() {
        JPopupMenu popup = new JPopupMenu();
        LocalDate start = getDateOrNull() == null ? LocalDate.now() : getDate();
        JComboBox<Month> month = Ui.combo(List.of(Month.values()), m -> m.getDisplayName(TextStyle.FULL, Locale.ENGLISH), null);
        month.setSelectedItem(start.getMonth());
        // A combo inside a popup needs its own heavyweight list, otherwise it closes the calendar.
        month.setLightWeightPopupEnabled(false);
        JSpinner year = new JSpinner(new SpinnerNumberModel(start.getYear(), 1890, 2200, 1));
        year.setEditor(new JSpinner.NumberEditor(year, "0000"));
        JPanel days = new JPanel(new GridLayout(0, 7, 2, 2));
        days.setOpaque(false);
        Runnable fill = () -> {
            days.removeAll();
            for (String d : new String[]{"Mo", "Tu", "We", "Th", "Fr", "Sa", "Su"}) {
                JLabel l = Ui.label(d, 11, true, Theme.MUTED);
                l.setHorizontalAlignment(SwingConstants.CENTER);
                days.add(l);
            }
            YearMonth shown = YearMonth.of((Integer) year.getValue(), Ui.chosen(month));
            for (int i = 1; i < shown.atDay(1).getDayOfWeek().getValue(); i++) days.add(new JLabel());
            for (int d = 1; d <= shown.lengthOfMonth(); d++) {
                LocalDate date = shown.atDay(d);
                JButton b = Ui.button(String.valueOf(d), date.equals(getDateOrNull()) ? Theme.Kind.PRIMARY : Theme.Kind.SECONDARY, () -> {
                    setDate(date);
                    popup.setVisible(false);
                });
                b.setBorder(new EmptyBorder(6, 4, 6, 4));
                b.setFont(Theme.font(12, date.equals(LocalDate.now())));
                b.getAccessibleContext().setAccessibleName(Fmt.date(date));
                days.add(b);
            }
            if (popup.isVisible()) popup.pack();
            days.revalidate();
            days.repaint();
        };
        month.addActionListener(e -> fill.run());
        year.addChangeListener(e -> fill.run());
        fill.run();
        JPanel head = new JPanel(new BorderLayout(6, 0));
        head.setOpaque(false);
        head.add(month, BorderLayout.CENTER);
        head.add(year, BorderLayout.EAST);
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setBackground(Theme.BG);
        body.setBorder(new EmptyBorder(10, 10, 10, 10));
        body.add(head, BorderLayout.NORTH);
        body.add(days, BorderLayout.CENTER);
        popup.add(body);
        popup.show(this, 0, getHeight() + 2);
    }
}
