package gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * A form that stays open until it succeeds. Every field shows its rule before the user types, its own
 * error underneath, and nothing that was typed is lost when something is wrong.
 * Enter submits, Esc cancels.
 */
public class FormDialog extends JDialog {
    private static final long serialVersionUID = 1L;

    /** Throws (a ValidationException) when the text is not acceptable. */
    public interface Check { void run(String text) throws Exception; }

    /** One label + control + hint + error. Hidden rows are not checked. */
    public static final class Row {
        private final JPanel panel;
        private final JComponent control;
        private final JTextArea error = Ui.paragraph("", 12, Theme.DANGER);
        private Ui.Job check = () -> { };

        private Row(String label, JComponent control, String hint) {
            this.control = control;
            JLabel name = Ui.label(label, 13, true, Theme.NAVY);
            name.setLabelFor(control);
            control.getAccessibleContext().setAccessibleName(label);
            if (hint != null) control.getAccessibleContext().setAccessibleDescription(hint);
            error.setVisible(false);
            List<Component> parts = new ArrayList<>(List.of(name, control));
            if (hint != null) parts.add(Ui.paragraph(hint, 12, Theme.MUTED));
            parts.add(error);
            panel = Ui.stack(4, parts.toArray(Component[]::new));
        }
        public Row check(Ui.Job check) { this.check = check; return this; }
        public void setVisible(boolean visible) { panel.setVisible(visible); }
        private void show(String message) {
            error.setText(message == null ? "" : message);
            error.setVisible(message != null);
        }
    }

    private final List<Row> rows = new ArrayList<>();
    private final List<Component> parts = new ArrayList<>();
    private final JTextArea problem = Ui.paragraph("", 13, Theme.DANGER);
    private final JButton submit;
    private final int width;
    private Ui.Job onSubmit = () -> { };
    private boolean saved;

    public FormDialog(Component owner, String title, String intro, String submitText) {
        this(owner, title, intro, submitText, 460);
    }

    public FormDialog(Component owner, String title, String intro, String submitText, int width) {
        super(owner == null ? null : SwingUtilities.getWindowAncestor(owner) == null && owner instanceof Window w
                ? w : SwingUtilities.getWindowAncestor(owner), title, ModalityType.APPLICATION_MODAL);
        this.width = width;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        parts.add(Ui.label(title, 20, true, Theme.NAVY));
        if (intro != null) parts.add(Ui.paragraph(intro, 13, Theme.MUTED));
        submit = Ui.button(submitText, Theme.Kind.PRIMARY, this::submit);
        problem.setVisible(false);
    }

    // ---------------- building ----------------

    public Row add(String label, JComponent control, String hint) {
        Row row = new Row(label, control, hint);
        rows.add(row);
        parts.add(row.panel);
        return row;
    }

    /** Anything that is not a field, for example a note or a table. */
    public void add(JComponent free) { parts.add(free); }

    public JTextField text(String label, String hint, String value, Check check) {
        JTextField field = new JTextField(value, 24);
        add(label, field, hint).check(() -> check.run(field.getText()));
        return field;
    }

    public PasswordField password(String label, String hint, Check check) {
        PasswordField field = new PasswordField();
        add(label, field, hint).check(() -> check.run(field.text()));
        return field;
    }

    public JTextArea area(String label, String hint, int lines, Check check) {
        JTextArea area = Ui.textArea(lines, label);
        JScrollPane scroll = Ui.scroll(area);
        scroll.setPreferredSize(new Dimension(200, area.getPreferredSize().height + 8));
        Row row = add(label, scroll, hint);
        row.check(() -> check.run(area.getText()));
        return area;
    }

    /** Runs after every field passed its check. If it throws, the form stays open and says why. */
    public void onSubmit(Ui.Job job) { onSubmit = job; }

    /** A password field with a button that shows what was typed. */
    public static final class PasswordField extends JPanel {
        private static final long serialVersionUID = 1L;
        final JPasswordField field = new JPasswordField(20);
        PasswordField() {
            super(new BorderLayout(6, 0));
            setOpaque(false);
            char dot = field.getEchoChar();
            JButton show = Theme.style(new JButton("Show"), Theme.Kind.SECONDARY);
            show.setToolTipText("Show or hide the password");
            show.addActionListener(e -> {
                boolean hidden = field.getEchoChar() != 0;
                field.setEchoChar(hidden ? (char) 0 : dot);
                show.setText(hidden ? "Hide" : "Show");
            });
            add(field, BorderLayout.CENTER);
            add(show, BorderLayout.EAST);
        }
        public String text() { return new String(field.getPassword()); }
        @Override public boolean requestFocusInWindow() { return field.requestFocusInWindow(); }
    }

    // ---------------- running ----------------

    /** Shows the form; true if it was submitted successfully. */
    public boolean open() {
        JPanel form = Ui.stack(14, parts.toArray(Component[]::new));
        form.setBorder(new EmptyBorder(22, 26, 18, 26));
        JScrollPane scroll = Ui.scroll(new Ui.WidthTracking(form));
        scroll.setBorder(null);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(Ui.button("Cancel", Theme.Kind.SECONDARY, this::dispose));
        buttons.add(submit);
        JPanel foot = Ui.stack(10, problem, buttons);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER), new EmptyBorder(14, 26, 16, 26)));

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);
        root.add(scroll, BorderLayout.CENTER);
        root.add(foot, BorderLayout.SOUTH);
        setContentPane(root);
        getRootPane().setDefaultButton(submit);
        getRootPane().registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        fit();
        setLocationRelativeTo(getOwner());
        setVisible(true);
        return saved;
    }

    /** Wrapped text only knows its height once it has a width, so lay out at the final width first. */
    private void fit() {
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(width, screen.height);
        addNotify();
        validate();
        validate();
        Insets in = getInsets();
        Component center = ((BorderLayout) getContentPane().getLayout()).getLayoutComponent(BorderLayout.CENTER);
        Component south = ((BorderLayout) getContentPane().getLayout()).getLayoutComponent(BorderLayout.SOUTH);
        int content = ((JScrollPane) center).getViewport().getView().getPreferredSize().height;
        // Room for a few error lines, so the form does not need to scroll as soon as one appears.
        int wanted = content + south.getPreferredSize().height + in.top + in.bottom + 44;
        setSize(width, Math.min(wanted, screen.height - 40));
        setMinimumSize(new Dimension(Math.min(width, 400), 300));
    }

    /** Package-visible so the GUI test can press the button. */
    void submit() {
        Row first = null;
        problem.setVisible(false);
        for (Row row : rows) {
            row.show(null);
            if (!row.panel.isVisible()) continue;
            try {
                row.check.run();
            } catch (Exception e) {
                row.show(Ui.message(e));
                if (first == null) first = row;
            }
        }
        if (first == null) {
            try {
                onSubmit.run();
                saved = true;
                dispose();
                return;
            } catch (Exception e) {
                problem.setText(Ui.message(e));
                problem.setVisible(true);
            }
        }
        revalidate();
        repaint();
        if (first != null) {
            JComponent target = first.control instanceof JScrollPane s ? (JComponent) s.getViewport().getView() : first.control;
            target.requestFocusInWindow();
            first.panel.scrollRectToVisible(new Rectangle(0, 0, first.panel.getWidth(), first.panel.getHeight()));
        }
    }
}
