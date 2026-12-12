package Backend.hospital;

public abstract class Person extends Entity{
    private  String name,phone;
    private static final int MAX_NAME_LENGTH = 50;

    protected Person(String id, String name, String phone) {
        super(id);
        this.name = validateName(name);
        this.phone = validatePhone(phone);
    }

    public String getName() { return name; }
    public String getPhone() { return phone; }

    public void setName(String name) { this.name = validateName(name); }
    public void setPhone(String phone) { this.phone = validatePhone(phone); }

    protected static String validateName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");

        if (clean.length() < 2 || clean.length() > 50) {
            throw new IllegalArgumentException("Name must be 2 to 50 characters.");
        }
        if (!clean.matches("[\\p{L}\\p{M}]+( [\\p{L}\\p{M}]+)*")) {
            throw new IllegalArgumentException("Name must contain letters only.");
        }
        return clean;
    }

    protected static String validatePhone(String phone) {
        String clean = phone == null ? "" : phone.replaceAll("[\\s-]", "");

        if (!clean.matches("[0-9]{11}")) {
            throw new IllegalArgumentException("Phone must be exactly 11 digits.");
        }
        return clean;
    }
}
