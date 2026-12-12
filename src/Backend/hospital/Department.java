package Backend.hospital;

public class Department extends Entity{
    private String name;

    public Department(String id, String name) {
        super(id);
        this.name = validateName(name);
    }

    public String getName() { return name; }

    public void setName(String name) { this.name = validateName(name); }

    private static String validateName(String name) {
        String clean = name == null ? "" : name.trim().replaceAll("\\s+", " ");

        if (clean.length() < 2 || clean.length() > 50
                || !clean.matches("[\\p{L}\\p{M}]+( [\\p{L}\\p{M}]+)*")) {
            throw new IllegalArgumentException("Department name must be 2 to 50 letters.");
        }
        return clean;
    }

}
