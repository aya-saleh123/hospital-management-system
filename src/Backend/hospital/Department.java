package Backend.hospital;

public class Department extends Entity{
    private String departmentName;

    public Department(String id, String departmentName) {
        super(id);
        this.departmentName = validateName(departmentName);
    }

    public String getName() { return departmentName; }

    public void setName(String name) { this.departmentName = validateName(departmentName); }

    private static String validateName(String departmentName) {
        String clean = departmentName == null ? "" : departmentName.trim().replaceAll("\\s+", " ");

        if (clean.length() < 2 || clean.length() > 50
                || !clean.matches("[\\p{L}\\p{M}]+( [\\p{L}\\p{M}]+)*")) {
            throw new IllegalArgumentException("Department name must be 2 to 50 letters.");
        }
        return clean;
    }

}
