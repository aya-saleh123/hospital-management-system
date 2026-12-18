package backend.hospital;

import static backend.hospital.Validations.validateName;

public class Department extends Entity{
    /** Fixed to the value of the first released version, so existing data files still load. */
    private static final long serialVersionUID = -7656303714905400428L;

    private String departmentName;
    public static final String ID_PREFIX = "DEP";

    public Department(String id, String departmentName) {
        super(id);
        this.departmentName = validateName(departmentName);
    }

    public String getName() { return departmentName; }

    public void setName(String name) { this.departmentName = validateName(name); }


}
