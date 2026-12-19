package backend.hospital;

import static backend.hospital.Validations.validateName;

public class Department extends Entity{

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
