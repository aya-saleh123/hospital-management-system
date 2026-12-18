package gui;

import backend.hospital.Role;
import backend.hospital.User;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Sign-in. The role comes from the account, so nobody has to choose it. */
public class LoginFrame extends JFrame {
    private static final long serialVersionUID = 1L;

    private final transient AppContext context;
    private final JTextField username = new JTextField();
    private final FormDialog.PasswordField password = new FormDialog.PasswordField();
    private final JTextArea error = Ui.paragraph("", 13, Theme.DANGER);

    public LoginFrame(AppContext context) {
        this.context = context;
        setTitle("CareFlow | Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1040, 690);
        setMinimumSize(new Dimension(820, 560));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new GridBagLayout());
        root.setBackground(Theme.BG);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.weightx = 0.42;
        root.add(brand(), g);
        g.weightx = 0.58;
        root.add(form(), g);
        setContentPane(root);
    }

    private JPanel brand() {
        JPanel brand = new JPanel(new GridBagLayout());
        brand.setBackground(Theme.NAVY);
        brand.setPreferredSize(new Dimension(340, 400));
        brand.setMinimumSize(new Dimension(300, 400));
        brand.setBorder(new EmptyBorder(40, 40, 40, 36));
        JTextArea headline = Ui.paragraph("Care, coordinated. Every detail in flow.", 28, Color.WHITE);
        headline.setFont(Theme.font(28, true));
        GridBagConstraints g = new GridBagConstraints();
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        brand.add(Ui.stack(16, Ui.label("CareFlow", 32, true, Theme.PEACH), headline,
                Ui.paragraph("A calmer, clearer workspace for the people who keep a hospital moving.", 14,
                        new Color(0xD3DCE6))), g);
        return brand;
    }

    private JPanel form() {
        JLabel userLabel = Ui.label("Username", 13, true, Theme.NAVY);
        userLabel.setLabelFor(username);
        JLabel passwordLabel = Ui.label("Password", 13, true, Theme.NAVY);
        passwordLabel.setLabelFor(password.field);
        error.setVisible(false);
        JButton signIn = Ui.button("Sign in", Theme.Kind.PRIMARY, this::authenticate);
        JPanel form = Ui.stack(18,
                Ui.stack(4, Ui.label("Welcome back", 27, true, Theme.NAVY), Ui.muted("Sign in to your workspace")),
                Ui.stack(5, userLabel, username),
                Ui.stack(5, passwordLabel, password),
                error,
                signIn,
                Ui.stack(8, Ui.muted("New here as a doctor?"),
                        Ui.button("Create a doctor account", Theme.Kind.SECONDARY, this::signUp)),
                Ui.paragraph("Other staff accounts are created by the administrator.", 12, Theme.MUTED));
        form.setPreferredSize(new Dimension(360, 440));
        JPanel right = new JPanel(new GridBagLayout());
        right.setBackground(Theme.BG);
        right.add(form);
        getRootPane().setDefaultButton(signIn);
        return right;
    }

    private void authenticate() {
        String problem = null;
        try {
            if (username.getText().isBlank() || password.text().isEmpty()) {
                problem = "Enter your username and password.";
            } else if (!context.userService.login(username.getText(), password.text())) {
                problem = "Incorrect username or password, or the account is inactive.";
                password.field.setText("");
            } else {
                User user = context.access.getUser();
                if (user.getRole() == Role.DOCTOR && user.getDoctorId() == null) {
                    context.userService.logout();
                    problem = "This doctor account has no profile. Contact the administrator.";
                } else {
                    new MainFrame(context, user).setVisible(true);
                    dispose();
                    return;
                }
            }
        } catch (RuntimeException e) {
            context.userService.logout();
            problem = Ui.message(e);
        }
        error.setText(problem);
        error.setVisible(true);
        revalidate();
        password.requestFocusInWindow();
    }

    private void signUp() {
        String created = Dialogs.registerDoctor(this, context, false);
        if (created != null) {
            username.setText(created);
            password.requestFocusInWindow();
            Ui.toast(getContentPane(), "Account created. You can sign in now.");
        }
    }
}
