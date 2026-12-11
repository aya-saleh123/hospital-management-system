package hospital.pharmacy;

import hospital.Entity;

public class Medication extends Entity {
    static String id="MED_001";
    String name;
    String	category;
    Double unitPrice;
    boolean active;
    public Medication()
    {
        super("MED_001");
    }
}
