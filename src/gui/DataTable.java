package gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * A table of objects: sortable columns, coloured status badges, an empty-state text and buttons that
 * act on the selected row. New rows keep the selection, so a live refresh never loses the user's place.
 */
public class DataTable<T> extends JPanel {
    private static final long serialVersionUID = 1L;

    private record Column<T>(String name, int width, Function<T, Object> value) { }

    /** A status shown as a coloured pill. The text always carries the meaning; the colour only helps. */
    public record Badge(String text, Color back, Color ink) implements Comparable<Badge> {
        @Override public int compareTo(Badge other) { return text.compareToIgnoreCase(other.text); }
        @Override public String toString() { return text; }

        public static Badge of(Object status) {
            String name = String.valueOf(status).toUpperCase().replace(' ', '_');
            String text = Fmt.words(name);
            return switch (name) {
                case "ACTIVE", "COMPLETED", "PAID", "DISPENSED", "IN_STOCK", "RESULT_READY", "FULL", "READY" ->
                        new Badge(text, new Color(0xDDEFE8), new Color(0x1F5E4C));
                case "WAITING", "PARTIALLY_PAID", "PARTIALLY_DISPENSED", "PARTIAL", "LOW_STOCK", "CALLED", "PENDING",
                     "REQUESTED", "HIGH", "WAITING_FOR_PHARMACY" -> new Badge(text, new Color(0xFBEBCB), new Color(0x7A4B00));
                case "CANCELLED", "NO_SHOW", "REJECTED", "OUT_OF_STOCK", "UNPAID", "URGENT", "NO_RESPONSE" ->
                        new Badge(text, new Color(0xF8DDE0), new Color(0x8C2F3B));
                case "BOOKED", "CHECKED_IN", "IN_PROGRESS", "IN_CONSULTATION" ->
                        new Badge(text, new Color(0xDCE7F3), new Color(0x163A5F));
                default -> new Badge(text, new Color(0xE9ECEF), new Color(0x4A5561));
            };
        }
    }

    private final List<Column<T>> columns = new ArrayList<>();
    private final List<Runnable> selectionListeners = new ArrayList<>();
    private final Function<T, Object> key;
    private final JLabel count = Ui.muted("");
    private final JPanel filters = Ui.row();
    private final JPanel actions = Ui.row();
    private List<T> rows = List.of();
    /** The cell values at the moment of loading, so painting never depends on data that changes meanwhile. */
    private Object[][] cells = {};
    private String emptyText = "Nothing to show yet.";
    private Consumer<T> open;
    private boolean updating;
    private Object selectWhenLoaded;

    private final AbstractTableModel model = new AbstractTableModel() {
        private static final long serialVersionUID = 1L;
        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return columns.size(); }
        @Override public String getColumnName(int c) { return columns.get(c).name; }
        @Override public Object getValueAt(int r, int c) { return cells[r][c]; }
    };

    private final JTable table = new JTable() {
        private static final long serialVersionUID = 1L;
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getRowCount() == 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setFont(Theme.font(13, false));
                g2.setColor(Theme.MUTED);
                Rectangle view = getVisibleRect();
                int x = Math.max(12, view.x + (view.width - g2.getFontMetrics().stringWidth(emptyText)) / 2);
                g2.drawString(emptyText, x, view.y + Math.min(view.height / 2, 70) + 5);
                g2.dispose();
            }
        }
        @Override public String getToolTipText(MouseEvent e) {
            int r = rowAtPoint(e.getPoint()), c = columnAtPoint(e.getPoint());
            if (r < 0 || c < 0) return null;
            String text = display(getValueAt(r, c));
            return text.isEmpty() || text.startsWith("<") ? null : text;
        }
    };

    /** key identifies a row (its ID), so the same row can be selected again after a refresh. */
    public DataTable(Function<T, Object> key) {
        super(new BorderLayout(0, 6));
        this.key = key;
        setOpaque(false);
        table.setRowHeight(36);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        if (table.getTableHeader().getDefaultRenderer() instanceof DefaultTableCellRenderer header)
            header.setHorizontalAlignment(SwingConstants.LEFT);
        table.setDefaultRenderer(Object.class, new CellRenderer());
        table.setAutoCreateColumnsFromModel(false);
        // Tab leaves the table instead of walking through every cell.
        table.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        table.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        table.getSelectionModel().addListSelectionListener(e -> { if (!e.getValueIsAdjusting() && !updating) selectionChanged(); });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) openSelected(); }
        });
        table.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "open");
        table.getActionMap().put("open", new AbstractAction() {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent e) { openSelected(); }
        });

        filters.setVisible(false);
        actions.setVisible(false);
        add(Ui.stack(0, filters, actions), BorderLayout.NORTH);
        add(Ui.scroll(table), BorderLayout.CENTER);
        count.setBorder(new EmptyBorder(0, 8, 0, 0));
        add(count, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(480, 260));
    }

    // ---------------- set-up ----------------

    public DataTable<T> column(String name, int width, Function<T, Object> value) {
        columns.add(new Column<>(name, width, value));
        return this;
    }

    public DataTable<T> badge(String name, int width, Function<T, Object> status) {
        return column(name, width, row -> {
            Object value = status.apply(row);
            return value == null ? null : Badge.of(value);
        });
    }

    public DataTable<T> empty(String text) { emptyText = text; return this; }

    /** Double-click or Enter on a row. */
    public DataTable<T> onOpen(Consumer<T> action) { open = action; return this; }

    public DataTable<T> onSelect(Runnable listener) { selectionListeners.add(listener); return this; }

    public DataTable<T> filter(JComponent... controls) {
        for (JComponent c : controls) filters.add(c);
        filters.setVisible(true);
        return this;
    }

    /** A button for the selected row; it is only enabled when it makes sense for that row. */
    public JButton action(String text, Theme.Kind kind, Predicate<T> enabled, Consumer<T> action) {
        JButton b = Ui.button(text, kind, () -> { T row = selected(); if (row != null && enabled.test(row)) action.accept(row); });
        b.setToolTipText("Select a row first");
        selectionListeners.add(() -> {
            T row = selected();
            b.setEnabled(row != null && enabled.test(row));
            b.setToolTipText(row == null ? "Select a row first" : b.isEnabled() ? null : "Not possible in the current status");
        });
        b.setEnabled(false);
        actions.add(b);
        actions.setVisible(true);
        return b;
    }

    public DataTable<T> build(String accessibleName) {
        table.setModel(model);
        table.createDefaultColumnsFromModel();
        TableRowSorter<AbstractTableModel> sorter = new TableRowSorter<>(model);
        for (int i = 0; i < columns.size(); i++) {
            sorter.setComparator(i, DataTable::compareValues);
            table.getColumnModel().getColumn(i).setPreferredWidth(columns.get(i).width);
        }
        table.setRowSorter(sorter);
        table.getAccessibleContext().setAccessibleName(accessibleName);
        return this;
    }

    // ---------------- use ----------------

    public void setRows(List<T> newRows) {
        T before = selected();
        Object wanted = selectWhenLoaded != null ? selectWhenLoaded : before == null ? null : key.apply(before);
        selectWhenLoaded = null;
        updating = true;
        try {
            List<T> loaded = List.copyOf(newRows);
            cells = loaded.stream().map(row -> columns.stream().map(col -> col.value.apply(row)).toArray()).toArray(Object[][]::new);
            rows = loaded;
            model.fireTableDataChanged();
            for (int i = 0; wanted != null && i < rows.size(); i++) {
                if (wanted.equals(key.apply(rows.get(i)))) {
                    int view = table.convertRowIndexToView(i);
                    table.setRowSelectionInterval(view, view);
                    break;
                }
            }
        } finally {
            updating = false;
        }
        count.setText(rows.size() == 1 ? "1 record" : rows.size() + " records");
        selectionChanged();
    }

    /** A row that was just created may not be loaded yet; then it is selected by the next setRows. */
    public void select(Object wantedKey) {
        selectWhenLoaded = null;
        for (int i = 0; i < rows.size(); i++) {
            if (wantedKey.equals(key.apply(rows.get(i)))) {
                int view = table.convertRowIndexToView(i);
                table.setRowSelectionInterval(view, view);
                table.scrollRectToVisible(table.getCellRect(view, 0, true));
                return;
            }
        }
        selectWhenLoaded = wantedKey;
    }

    public T selected() {
        int view = table.getSelectedRow();
        return view < 0 || view >= table.getRowCount() ? null : rows.get(table.convertRowIndexToModel(view));
    }

    public List<T> rows() { return rows; }

    private void openSelected() {
        T row = selected();
        if (row != null && open != null) open.accept(row);
    }

    private void selectionChanged() { List.copyOf(selectionListeners).forEach(Runnable::run); }

    // ---------------- cells ----------------

    private static String display(Object value) {
        if (value == null) return "";
        if (value instanceof LocalDateTime t) return Fmt.dateTime(t);
        if (value instanceof LocalDate d) return Fmt.date(d);
        if (value instanceof LocalTime t) return Fmt.time(t);
        if (value instanceof Double money) return Fmt.money(money);
        return value.toString();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compareValues(Object a, Object b) {
        if (a == null || b == null) return a == b ? 0 : a == null ? -1 : 1;
        if (a instanceof String x && b instanceof String y) return x.compareToIgnoreCase(y);
        if (a instanceof Comparable x && a.getClass() == b.getClass()) return x.compareTo(b);
        return a.toString().compareTo(b.toString());
    }

    private static final class CellRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        private Badge badge;

        CellRenderer() { putClientProperty("html.disable", Boolean.TRUE); }

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, display(value), selected, false, row, column);
            badge = value instanceof Badge b ? b : null;
            setBorder(new EmptyBorder(0, 10, 0, 10));
            setHorizontalAlignment(value instanceof Number ? RIGHT : LEFT);
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            if (badge == null) { super.paintComponent(g); return; }
            g.setColor(getBackground());
            g.fillRect(0, 0, getWidth(), getHeight());
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setFont(Theme.font(11, true));
            FontMetrics fm = g2.getFontMetrics();
            int width = fm.stringWidth(badge.text) + 18, height = 22, y = (getHeight() - height) / 2;
            g2.setColor(badge.back);
            g2.fillRoundRect(8, y, width, height, height, height);
            g2.setColor(badge.ink);
            g2.drawString(badge.text, 17, y + (height + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }
}
