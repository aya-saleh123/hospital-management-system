package gui;

import exceptions.HospitalExceptions;
import exceptions.PersistenceException;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.ActionListener;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Small building blocks shared by every screen. */
public final class Ui {
    private Ui() { }

    /** Work started by a click; it may fail in any of the ways the services can fail. */
    public interface Job { void run() throws Exception; }

    // ---------------- text ----------------

    public static JLabel label(String text, int size, boolean bold, Color color) {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", Boolean.TRUE);      // data is shown as typed, never as markup
        l.setFont(Theme.font(size, bold));
        l.setForeground(color);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
    public static JLabel heading(String text) { return label(text, 15, true, Theme.NAVY); }
    public static JLabel muted(String text) { return label(text, 12, false, Theme.MUTED); }

    /** Text that wraps to the available width (a JLabel does not). */
    public static JTextArea paragraph(String text, int size, Color color) {
        JTextArea a = new JTextArea(text) {
            private static final long serialVersionUID = 1L;
            /** The height depends on the width, so a new width may need one more layout. */
            @Override public void setBounds(int x, int y, int width, int height) {
                boolean resized = width != getWidth();
                super.setBounds(x, y, width, height);
                if (resized && getPreferredSize().height != height) SwingUtilities.invokeLater(this::revalidate);
            }
        };
        a.setEditable(false);
        a.setFocusable(false);
        a.setOpaque(false);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        // Changing the text must not scroll the page to it.
        ((javax.swing.text.DefaultCaret) a.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);
        a.setBorder(null);
        a.setFont(Theme.font(size, false));
        a.setForeground(color);
        a.setAlignmentX(Component.LEFT_ALIGNMENT);
        return a;
    }

    // ---------------- layout ----------------

    /** A vertical stack in which every part uses the full width. */
    public static JPanel stack(int gap, Component... parts) {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTHWEST;
        for (int i = 0; i < parts.length; i++) {
            g.gridy = i;
            g.insets = new Insets(i == 0 ? 0 : gap, 0, 0, 0);
            p.add(parts[i], g);
        }
        return p;
    }

    /** A row that wraps onto a new line when the window is too narrow. */
    public static JPanel row(Component... parts) {
        JPanel p = new JPanel(new WrapLayout());
        p.setOpaque(false);
        for (Component c : parts) p.add(c);
        return p;
    }

    public static JPanel card(Component... parts) {
        JPanel p = stack(8, parts);
        p.setOpaque(true);
        p.setBackground(Theme.BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER), new EmptyBorder(14, 16, 14, 16)));
        return p;
    }

    /** Title above a component that takes the remaining space. */
    public static JPanel section(String title, Component body) {
        JPanel p = new JPanel(new BorderLayout(0, 10));
        p.setBackground(Theme.BG);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Theme.BORDER), new EmptyBorder(14, 16, 14, 16)));
        p.add(heading(title), BorderLayout.NORTH);
        p.add(body, BorderLayout.CENTER);
        return p;
    }

    public static JPanel metric(String name, String value, String hint) {
        return card(label(name, 12, true, Theme.MUTED), label(value, 24, true, Theme.NAVY), label(hint, 11, false, Theme.MUTED));
    }

    public static JScrollPane scroll(Component c) {
        JScrollPane s = new JScrollPane(c);
        s.getVerticalScrollBar().setUnitIncrement(18);
        s.getViewport().setBackground(Theme.BG);
        return s;
    }

    /** For a scroll pane whose content must follow its width instead of growing sideways. */
    public static class WidthTracking extends JPanel implements Scrollable {
        private static final long serialVersionUID = 1L;
        public WidthTracking(Component content) {
            super(new BorderLayout());
            setOpaque(false);
            add(content, BorderLayout.NORTH);
        }
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return r.height - 40; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    // ---------------- controls ----------------

    public static JButton button(String text, Theme.Kind kind, Runnable action) {
        JButton b = Theme.style(new JButton(text), kind);
        b.addActionListener(e -> action.run());
        return b;
    }

    public static JTextArea textArea(int rows, String name) {
        JTextArea a = new JTextArea(rows, 20);
        a.setLineWrap(true);
        a.setWrapStyleWord(true);
        a.getAccessibleContext().setAccessibleName(name);
        // Tab moves to the next field; a tab character is never useful in a form.
        a.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);
        a.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        return a;
    }

    /** placeholder != null adds an empty first choice with that text, so nothing is chosen by accident. */
    public static <T> JComboBox<T> combo(List<? extends T> items, Function<T, String> text, String placeholder) {
        JComboBox<T> box = new JComboBox<>();
        setItems(box, items, placeholder != null);
        ListCellRenderer<Object> base = new DefaultListCellRenderer();
        ((JComponent) base).putClientProperty("html.disable", Boolean.TRUE);
        box.setRenderer((list, value, index, selected, focus) -> {
            String shown = value == null ? Objects.toString(placeholder, "") : text.apply(value);
            JLabel l = (JLabel) base.getListCellRendererComponent(list, shown, index, selected, focus);
            l.setBorder(new EmptyBorder(5, 6, 5, 6));
            if (value == null) l.setForeground(Theme.MUTED);
            return l;
        });
        box.setMaximumRowCount(12);
        return box;
    }

    /** Replaces the choices and keeps the current one if it still exists. */
    public static <T> void setItems(JComboBox<T> box, List<? extends T> items, boolean withEmpty) {
        Object before = box.getSelectedItem();
        ActionListener[] listeners = box.getActionListeners();
        for (ActionListener l : listeners) box.removeActionListener(l);
        box.removeAllItems();
        if (withEmpty) box.addItem(null);
        items.forEach(box::addItem);
        box.setSelectedItem(before);
        if (before == null && box.getItemCount() > 0) box.setSelectedIndex(0);
        // JComboBox keeps its own listener list in reverse order
        for (int i = listeners.length - 1; i >= 0; i--) box.addActionListener(listeners[i]);
    }

    @SuppressWarnings("unchecked")
    public static <T> T chosen(JComboBox<T> box) { return (T) box.getSelectedItem(); }

    public static JTextField search(String placeholder, Runnable onChange) {
        JTextField f = new JTextField(20) {
            private static final long serialVersionUID = 1L;
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getText().isEmpty()) {
                    ((Graphics2D) g).setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g.setColor(Theme.MUTED);
                    g.setFont(getFont());
                    g.drawString(placeholder, getInsets().left, getBaseline(getWidth(), getHeight()));
                }
            }
        };
        f.setToolTipText(placeholder);
        f.getAccessibleContext().setAccessibleName(placeholder);
        onTextChange(f, onChange);
        return f;
    }

    public static void onTextChange(javax.swing.text.JTextComponent field, Runnable action) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { action.run(); }
            @Override public void removeUpdate(DocumentEvent e) { action.run(); }
            @Override public void changedUpdate(DocumentEvent e) { }
        });
    }

    public static JPanel labelled(String text, JComponent field) {
        JLabel l = muted(text);
        l.setLabelFor(field);
        JPanel p = new JPanel(new BorderLayout(7, 0));
        p.setOpaque(false);
        p.add(l, BorderLayout.WEST);
        p.add(field, BorderLayout.CENTER);
        return p;
    }

    // ---------------- messages ----------------

    public static String message(Throwable e) {
        if (e instanceof PersistenceException) {
            return e.getMessage() + ". Nothing was changed. Check that the data folder can be written to, then try again.";
        }
        if (e instanceof HospitalExceptions && e.getMessage() != null) return e.getMessage().trim();
        e.printStackTrace();
        return "Something unexpected went wrong (" + e.getClass().getSimpleName() + "). Please try again.";
    }

    public static void error(Component parent, Throwable e) {
        JOptionPane.showMessageDialog(parent, wrapped(message(e)), "That did not work", JOptionPane.PLAIN_MESSAGE);
    }

    /** The safe answer is the default button, so pressing Enter by habit destroys nothing. */
    public static boolean confirm(Component parent, String title, String question, String yes) {
        Object[] options = {yes, "Go back"};
        return JOptionPane.showOptionDialog(parent, wrapped(question), title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0;
    }

    private static Component wrapped(String text) {
        JTextArea a = paragraph(text, 13, Theme.TEXT);
        a.setColumns(34);
        a.setSize(new Dimension(380, Short.MAX_VALUE));
        a.setPreferredSize(new Dimension(380, a.getPreferredSize().height));
        return a;
    }

    /** A short confirmation that disappears by itself. */
    public static void toast(Component anywhere, String text) {
        JRootPane root = SwingUtilities.getRootPane(anywhere);
        if (root == null) return;
        JLayeredPane layers = root.getLayeredPane();
        Arrays.stream(layers.getComponents()).filter(Toast.class::isInstance).forEach(layers::remove);
        Toast toast = new Toast(text);
        Dimension size = toast.getPreferredSize();
        toast.setBounds(layers.getWidth() - size.width - 28, layers.getHeight() - size.height - 28, size.width, size.height);
        layers.add(toast, JLayeredPane.POPUP_LAYER);
        layers.repaint();
        Timer timer = new Timer(4000, e -> { layers.remove(toast); layers.repaint(); });
        timer.setRepeats(false);
        timer.start();
    }

    private static final class Toast extends JLabel {
        private static final long serialVersionUID = 1L;
        Toast(String text) {
            super(text);
            putClientProperty("html.disable", Boolean.TRUE);
            setFont(Theme.font(13, true));
            setForeground(Color.WHITE);
            setBorder(new EmptyBorder(13, 18, 13, 18));
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.BLUE);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** FlowLayout that reports the height it really needs after wrapping. */
    public static final class WrapLayout extends FlowLayout {
        private static final long serialVersionUID = 1L;
        public WrapLayout() { super(FlowLayout.LEFT, 8, 6); }

        @Override public Dimension preferredLayoutSize(Container target) { return size(target); }
        @Override public Dimension minimumLayoutSize(Container target) { return new Dimension(60, size(target).height); }

        private Dimension size(Container target) {
            synchronized (target.getTreeLock()) {
                int available = target.getWidth();
                for (Container p = target.getParent(); available == 0 && p != null; p = p.getParent()) available = p.getWidth();
                if (available == 0) available = Integer.MAX_VALUE;
                Insets in = target.getInsets();
                int max = available - in.left - in.right - getHgap() * 2;
                int width = 0, rowWidth = 0, rowHeight = 0, height = 0;
                for (Component c : target.getComponents()) {
                    if (!c.isVisible()) continue;
                    Dimension d = c.getPreferredSize();
                    if (rowWidth > 0 && rowWidth + getHgap() + d.width > max) {
                        width = Math.max(width, rowWidth);
                        height += rowHeight + getVgap();
                        rowWidth = 0;
                        rowHeight = 0;
                    }
                    rowWidth += (rowWidth > 0 ? getHgap() : 0) + d.width;
                    rowHeight = Math.max(rowHeight, d.height);
                }
                width = Math.max(width, rowWidth);
                height += rowHeight;
                return new Dimension(width + in.left + in.right + getHgap() * 2, height + in.top + in.bottom + getVgap() * 2);
            }
        }
    }
}
