package backend.hospital;

import exceptions.*;

import static backend.hospital.Validations.*;

public class User extends Entity {
    // Preserve compatibility with users.dat created before doctor profiles were linked.
    private static final long serialVersionUID = -6597543201051872932L;
    private final String username;
    private String password;       // a PasswordHash; plain text only in files saved by older versions
    private final Role role;
    private final String doctorId; // null for non-doctor accounts and legacy accounts
    private boolean active;
    public static final String ID_PREFIX = "U";

    public User(String id, String username, String password, Role role, boolean active) {
        this(id, username, password, role, active, null);
    }

    public User(String id, String username, String password, Role role, boolean active, String doctorId) {
        super(id);
        this.username = validateUsername(username);
        this.password = PasswordHash.create(validatePassword(password));
        if (role == null) {
            throw new ValidationException("Role is required to be set");
        }
        this.role = role;
        if (role == Role.DOCTOR && doctorId != null && doctorId.isBlank()) {
            throw new ValidationException("Doctor profile link is invalid.");
        }
        if (role != Role.DOCTOR && doctorId != null) {
            throw new ValidationException("Only doctor accounts can be linked to a doctor profile.");
        }
        this.doctorId = doctorId;
        this.active = active;
    }

    public String getUsername() { return username; }
    public Role getRole() { return role; }
    public String getDoctorId() { return doctorId; }
    public boolean isActive() { return active; }

    public boolean passwordMatches(String typedPassword) {
        if (typedPassword == null) return false;
        return PasswordHash.isHash(password)
                ? PasswordHash.matches(typedPassword, password)
                : password.equals(typedPassword);
    }

    /** true for an account saved by an older version, whose password is still plain text. */
    public boolean hasPlainTextPassword() { return !PasswordHash.isHash(password); }

    /** Replaces a plain-text password with its hash. */
    public void protectPassword() {
        if (hasPlainTextPassword()) password = PasswordHash.create(password);
    }

    public void activate() {
        if (active) {
            throw new InvalidOperationException("User is already active.");
        }
        active = true;
    }

    public void deactivate() {
        if (!active) {
            throw new InvalidOperationException("User is already inactive.");
        }
        active = false;
    }



}