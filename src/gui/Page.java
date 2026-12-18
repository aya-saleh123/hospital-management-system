package gui;

import backend.hospital.Role;
import backend.hospital.User;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** One screen of the main window: a title, an optional main button and a body that can refresh itself. */
public abstract class Page extends JPanel {
    private static final long serialVersionUID = 1L;

    protected final transient MainFrame app;
    protected final transient AppContext c;
    protected final transient User user;
    private final JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
    private JButton main;
    private JTextField search;

    protected Page(MainFrame app, String title, String description) {
        super(new BorderLayout(0, 16));
        this.app = app;
        this.c = app.context();
        this.user = app.user();
        setBackground(Theme.BG);
        setBorder(new EmptyBorder(24, 28, 22, 28));
        buttons.setOpaque(false);
        JPanel head = new JPanel(new BorderLayout(16, 0));
        head.setOpaque(false);
        head.add(Ui.stack(4, Ui.label(title, 25, true, Theme.NAVY), Ui.paragraph(description, 12, Theme.MUTED)), BorderLayout.CENTER);
        head.add(buttons, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);
    }

    /** Reloads the data. Called when the page opens, after every saved change, and once a minute. */
    public abstract void refresh();

    /** Asked before another page opens; a page with unsaved text can refuse. */
    public boolean canLeave() { return true; }

    protected void body(JComponent component) { add(component, BorderLayout.CENTER); }

    /** A button in the page header. The last one added is the main action (Ctrl+N). */
    protected JButton headerButton(String text, Theme.Kind kind, Ui.Job job) {
        JButton b = Ui.button(text, kind, () -> run(job));
        buttons.add(b);
        if (kind == Theme.Kind.PRIMARY) { main = b; b.setToolTipText("Ctrl+N"); }
        return b;
    }

    protected JTextField searchField(String placeholder) {
        search = Ui.search(placeholder, this::refresh);
        search.setToolTipText(placeholder + "  (Ctrl+F)");
        return search;
    }

    void pressMainButton() { if (main != null && main.isEnabled()) main.doClick(); }
    void focusSearch() { if (search != null) { search.requestFocusInWindow(); search.selectAll(); } }

    /** Runs the work and explains a failure instead of losing it. */
    protected void run(Ui.Job job) {
        try {
            job.run();
        } catch (Exception e) {
            Ui.error(this, e);
        }
    }

    protected void toast(String text) { Ui.toast(app.getRootPane().getContentPane(), text); }

    protected boolean is(Role... roles) {
        for (Role r : roles) if (user.getRole() == r) return true;
        return false;
    }
}
