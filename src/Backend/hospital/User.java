package Backend.hospital;

public class User extends Entity {
    private final String username;
    private final String password;
    private final Role role;
    private boolean active;

    public User(String id, String username, String password, Role role, boolean active) {
        super(id);
        this.username = validateUsername(username);
        this.password = validatePassword(password);
        if (role == null) {
            throw new IllegalArgumentException("Role is requiredto be set");
        }
        this.role = role;
        this.active = active;
    }

    public String getUsername() { return username; }
    public Role getRole() { return role; }
    public boolean isActive() { return active; }

    public boolean passwordMatches(String typedPassword) {
        return password.equals(typedPassword);
    }

    public void activate() {
        if (active) {
            throw new IllegalStateException("User is already active.");
        }
        active = true;
    }

    public void deactivate() {
        if (!active) {
            throw new IllegalStateException("User is already inactive.");
        }
        active = false;
    }

    private static String validateUsername(String username) {
        String clean = username == null ? "" : username.trim();
        if (!clean.matches("\\w{3,20}")) {
            throw new IllegalArgumentException("Username must be 3 to 20 letters, digits or _.");
        }
        return clean;
    }

    private static String validatePassword(String password) {
        if (password == null || password.length() < 8 || password.contains(" ")) {
            throw new IllegalArgumentException("Password must be at least 8 characters, with no spaces.");
        }
        return password;
    }
}