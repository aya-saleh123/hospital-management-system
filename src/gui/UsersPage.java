package gui;

import backend.hospital.Role;
import backend.hospital.User;
import backend.hospital.Validations;
import exceptions.ValidationException;

import javax.swing.*;
import java.util.List;

/** Accounts and roles. Administrator only. */
public class UsersPage extends Page {
    private static final long serialVersionUID = 1L;

    private final JTextField search = searchField("Search username");
    private final JComboBox<Role> role = Ui.combo(List.of(Role.values()), Fmt::words, "All roles");
    private final DataTable<User> table;

    public UsersPage(MainFrame app) {
        super(app, "User Management", "Accounts that can sign in to CareFlow.");
        role.addActionListener(e -> refresh());
        table = new DataTable<User>(User::getId)
                .column("ID", 80, User::getId)
                .column("Username", 160, User::getUsername)
                .column("Role", 130, u -> Fmt.words(u.getRole()))
                .column("Doctor profile", 180, u -> u.getDoctorId() == null ? "" : c.doctorName(u.getDoctorId()))
                .badge("Status", 100, u -> u.isActive() ? "ACTIVE" : "INACTIVE")
                .filter(search, role)
                .empty("No account matches.");
        table.action("Activate", Theme.Kind.SECONDARY, u -> !u.isActive(), u -> run(() -> c.userService.activate(u.getId())));
        table.action("Deactivate", Theme.Kind.DANGER, u -> u.isActive() && !u.getId().equals(user.getId()), u -> {
            if (Ui.confirm(this, "Deactivate account", u.getUsername() + " can no longer sign in.", "Deactivate"))
                run(() -> c.userService.deactivate(u.getId()));
        });
        body(table.build("Accounts"));
        headerButton("Register doctor", Theme.Kind.SECONDARY, () -> StaffPage.registerDoctor(this));
        headerButton("Register staff", Theme.Kind.PRIMARY, this::registerStaff);
    }

    private void registerStaff() {
        FormDialog f = new FormDialog(this, "Register staff account", "Doctors are registered with \"Register doctor\", because they also need a profile.",
                "Create account");
        JComboBox<Role> which = Ui.combo(List.of(Role.RECEPTIONIST, Role.PHARMACIST, Role.ACCOUNTANT, Role.ADMINISTRATOR),
                Fmt::words, "Choose a role");
        f.add("Role", which, null).check(() -> Dialogs.require(which, "Choose a role."));
        JTextField username = f.text("Username", "3 to 20 letters, digits or _.", "", t -> {
            Validations.validateUsername(t);
            if (c.users.findByUsername(t).isPresent()) throw new ValidationException("This username is already taken.");
        });
        FormDialog.PasswordField password = Dialogs.passwords(f);
        f.onSubmit(() -> c.userService.createUser(username.getText().trim(), password.text(), Ui.chosen(which)));
        if (f.open()) toast("Account created");
    }

    @Override public void refresh() {
        String text = search.getText().trim().toLowerCase();
        Role wanted = Ui.chosen(role);
        table.setRows(c.userService.findAll().stream().filter(u -> wanted == null || u.getRole() == wanted)
                .filter(u -> u.getUsername().toLowerCase().contains(text)).toList());
    }
}
