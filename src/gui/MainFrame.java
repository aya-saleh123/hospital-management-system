package gui;

import backend.hospital.Role;
import backend.hospital.User;
import backend.services.ChangeNotifier;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The window after signing in: sidebar, top bar and one Page at a time. It listens to the
 * ChangeNotifier (Observer pattern), so the visible page reloads after every saved change.
 */
public class MainFrame extends JFrame {
    private static final long serialVersionUID = 1L;

    private final transient AppContext c;
    private final transient User user;
    private final JPanel content = new JPanel(new BorderLayout());
    private final Map<String, JButton> navigation = new LinkedHashMap<>();
    private final AtomicBoolean refreshQueued = new AtomicBoolean();
    private final transient ChangeNotifier.Listener listener = changed -> queueRefresh();
    private final Timer clock = new Timer(60_000, e -> queueRefresh());
    private Page page;
    private boolean showingError;

    public MainFrame(AppContext context, User user) {
        this.c = context;
        this.user = user;
        setTitle("CareFlow | " + Fmt.words(user.getRole()));
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        Rectangle screen = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(1360, screen.width), Math.min(850, screen.height));
        setMinimumSize(new Dimension(Math.min(1050, screen.width), Math.min(700, screen.height)));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);
        root.add(sidebar(), BorderLayout.WEST);
        JPanel right = new JPanel(new BorderLayout());
        right.setBackground(Theme.BG);
        right.add(topBar(), BorderLayout.NORTH);
        content.setBackground(Theme.BG);
        right.add(content, BorderLayout.CENTER);
        root.add(right, BorderLayout.CENTER);
        setContentPane(root);
        shortcuts();

        c.notifier.subscribe(listener);
        clock.start();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (page == null || page.canLeave()) { release(); System.exit(0); }
            }
        });
        show("Overview");
    }

    AppContext context() { return c; }
    User user() { return user; }
    Page page() { return page; }

    // ---------------- navigation ----------------

    static List<String> pagesOf(Role role) {
        return switch (role) {
            case ADMINISTRATOR -> List.of("Overview", "Patients", "Appointments", "Patient Queue", "Consultations",
                    "Prescriptions", "Pharmacy & Inventory", "Billing", "Doctors & Departments", "Doctor Schedules",
                    "User Management", "Reports");
            case RECEPTIONIST -> List.of("Overview", "Patients", "Appointments", "Patient Queue");
            case DOCTOR -> List.of("Overview", "Patient Queue", "Consultations", "My Patients", "My Schedule");
            case PHARMACIST -> List.of("Overview", "Prescriptions", "Pharmacy & Inventory");
            case ACCOUNTANT -> List.of("Overview", "Billing", "Reports");
        };
    }

    private Page create(String name) {
        return switch (name) {
            case "Overview" -> new DashboardPage(this);
            case "Patients", "My Patients" -> new PatientsPage(this, name);
            case "Appointments" -> new AppointmentsPage(this);
            case "Patient Queue" -> new QueuePage(this);
            case "Consultations" -> new ConsultationsPage(this);
            case "Prescriptions" -> new PrescriptionsPage(this);
            case "Pharmacy & Inventory" -> new InventoryPage(this);
            case "Billing" -> new BillingPage(this);
            case "Doctors & Departments" -> new StaffPage(this);
            case "Doctor Schedules", "My Schedule" -> new SchedulePage(this, name);
            case "User Management" -> new UsersPage(this);
            case "Reports" -> new ReportsPage(this);
            default -> throw new IllegalArgumentException(name);
        };
    }

    /** Opens a page of the sidebar. Returns false if the current page has unsaved text the user wants to keep. */
    final boolean show(String name) {
        if (page != null && !page.canLeave()) return false;
        display(create(name), name);
        return true;
    }

    /** Opens a page that belongs to a sidebar entry but is not listed there, for example one consultation. */
    final boolean open(Page next, String under) {
        if (page != null && !page.canLeave()) return false;
        display(next, under);
        return true;
    }

    private void display(Page next, String active) {
        page = next;
        navigation.forEach((name, button) -> {
            Theme.style(button, name.equals(active) ? Theme.Kind.NAV_ACTIVE : Theme.Kind.NAV);
            button.getAccessibleContext().setAccessibleDescription(name.equals(active) ? "Current page" : null);
        });
        content.removeAll();
        content.add(next, BorderLayout.CENTER);
        content.validate();
        refreshNow();
        content.revalidate();
        content.repaint();
        next.setFocusable(true);
        next.requestFocusInWindow();                // the keyboard continues in the page, not in the sidebar
    }

    // ---------------- live refresh ----------------

    /** Several changes of one operation lead to one refresh. */
    private void queueRefresh() {
        if (refreshQueued.compareAndSet(false, true)) {
            SwingUtilities.invokeLater(() -> { refreshQueued.set(false); refreshNow(); });
        }
    }

    private void refreshNow() {
        User current = c.access.getUser();
        if (page == null || current == null || !current.getId().equals(user.getId())) return;
        try {
            page.refresh();
        } catch (RuntimeException e) {
            if (showingError) return;                   // one message is enough, however many changes arrive
            showingError = true;
            try { Ui.error(this, e); } finally { showingError = false; }
        }
    }

    void release() {
        clock.stop();
        c.notifier.unsubscribe(listener);
        c.userService.logout();
    }

    private void signOut() {
        if (!page.canLeave()) return;
        if (!Ui.confirm(this, "Sign out", "Sign out of CareFlow?", "Sign out")) return;
        release();
        dispose();
        new LoginFrame(c).setVisible(true);
    }

    // ---------------- frame ----------------

    private JPanel topBar() {
        JPanel top = new JPanel(new BorderLayout());
        top.setBackground(Theme.BG);
        top.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER), new EmptyBorder(13, 28, 13, 28)));
        top.add(Ui.label(Fmt.words(user.getRole()) + " workspace", 12, true, Theme.MUTED), BorderLayout.WEST);
        top.add(Ui.label(Fmt.date(LocalDate.now()), 12, true, Theme.BLUE), BorderLayout.EAST);
        return top;
    }

    private JPanel sidebar() {
        JPanel items = new JPanel();
        items.setOpaque(false);
        items.setLayout(new BoxLayout(items, BoxLayout.Y_AXIS));
        int number = 1;
        for (String name : pagesOf(user.getRole())) {
            JButton b = Ui.button(name, Theme.Kind.NAV, () -> show(name));
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
            if (number <= 9) b.setToolTipText("Ctrl+" + number);
            navigation.put(name, b);
            items.add(b);
            items.add(Box.createVerticalStrut(2));
            number++;
        }
        JScrollPane scroll = new JScrollPane(items, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);

        JPanel side = new JPanel(new BorderLayout(0, 20));
        side.setBackground(Theme.NAVY);
        side.setPreferredSize(new Dimension(226, 0));
        side.setBorder(new EmptyBorder(24, 14, 18, 14));
        JPanel brand = Ui.stack(2, Ui.label("CareFlow", 24, true, Theme.PEACH),
                Ui.label("Hospital management", 12, false, new Color(0xA6B8CA)));
        brand.setBorder(new EmptyBorder(0, 10, 0, 0));
        side.add(brand, BorderLayout.NORTH);
        side.add(scroll, BorderLayout.CENTER);
        String name = user.getRole() == Role.DOCTOR ? c.doctorName(user.getDoctorId()) : user.getUsername();
        JPanel who = Ui.stack(2, Ui.label(name, 13, true, Color.WHITE),
                Ui.label(Fmt.words(user.getRole()), 12, false, new Color(0xA6B8CA)));
        who.setBorder(new EmptyBorder(0, 10, 4, 0));
        side.add(Ui.stack(8, who, Ui.button("Sign out", Theme.Kind.NAV, this::signOut)), BorderLayout.SOUTH);
        return side;
    }

    private void shortcuts() {
        List<String> names = List.copyOf(navigation.keySet());
        for (int i = 0; i < Math.min(9, names.size()); i++) {
            String name = names.get(i);
            key("ctrl " + (i + 1), () -> show(name));
        }
        key("F5", this::refreshNow);
        key("ctrl N", () -> page.pressMainButton());
        key("ctrl F", () -> page.focusSearch());
    }

    private void key(String stroke, Runnable action) {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(stroke), stroke);
        getRootPane().getActionMap().put(stroke, new AbstractAction() {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent e) { action.run(); }
        });
    }
}
