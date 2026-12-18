package backend.hospital;
import static backend.hospital.Validations.*;


public abstract class Person extends Entity{
    /** Fixed to the value of the first released version, so existing data files still load. */
    private static final long serialVersionUID = -8796316669951115997L;

    private String name, phone;

    protected Person(String id, String name, String phone) {
        super(id);
        this.name = validateName(name);
        this.phone = validatePhone(phone);
    }

    public String getName() { return name; }
    public String getPhone() { return phone; }

    public void setName(String name) { this.name = validateName(name); }
    public void setPhone(String phone) { this.phone = validatePhone(phone); }


}
