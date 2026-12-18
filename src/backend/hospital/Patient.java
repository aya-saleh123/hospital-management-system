package backend.hospital;

import exceptions.InvalidOperationException;

import java.time.LocalDate;
import java.time.Period;

import static backend.hospital.Validations.*;

public class Patient extends Person {
    /** Fixed to the value of the first released version, so existing data files still load. */
    private static final long serialVersionUID = 2340353089999565860L;

    private String address;
    private String emergencyContact;
    private LocalDate dateOfBirth;
    private boolean active;
    private Gender gender;          // null for patients registered before this field existed
    public static final String ID_PREFIX = "P";

    private Patient(String id, String name, String phone, String address,
                    String emergencyContact, LocalDate dateOfBirth, boolean active, Gender gender) {
        super(id, name, phone);
        this.address = validateAddress(address);
        this.emergencyContact = validatePhone(emergencyContact);
        this.dateOfBirth = validateDateOfBirth(dateOfBirth);
        this.active = active;
        this.gender = gender;
    }

    public String getAddress() { return address; }
    public String getEmergencyContact() { return emergencyContact; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public boolean isActive() { return active; }
    /** May be null (not recorded). */
    public Gender getGender() { return gender; }

    public int getAge(LocalDate today) { return Period.between(dateOfBirth, today).getYears(); }

    public void setAddress(String address) { this.address = validateAddress(address); }
    public void setEmergencyContact(String contact) { this.emergencyContact = validatePhone(contact); }
    public void setDateOfBirth(LocalDate date) { this.dateOfBirth = validateDateOfBirth(date); }
    public void setGender(Gender gender) { this.gender = gender; }

    public void activate() {
        if (active) throw new InvalidOperationException("Patient is already active.");
        active = true;
    }

    public void deactivate() {
        if (!active) throw new InvalidOperationException("Patient is already inactive.");
        active = false;
    }


    // Builder pattern (creational)
    public static class Builder {
        private String id, name, phone, address, emergencyContact;
        private LocalDate dateOfBirth;
        private boolean active = true;
        private Gender gender;

        public Builder id(String id) { this.id = id; return this; }
        public Builder name(String name) { this.name = name; return this; }
        public Builder phone(String phone) { this.phone = phone; return this; }
        public Builder address(String address) { this.address = address; return this; }
        public Builder emergencyContact(String contact) { this.emergencyContact = contact; return this; }
        public Builder dateOfBirth(LocalDate date) { this.dateOfBirth = date; return this; }
        public Builder active(boolean active) { this.active = active; return this; }

        public Builder gender(Gender gender) { this.gender = gender; return this; }

        public Patient build() {
            return new Patient(id, name, phone, address, emergencyContact, dateOfBirth, active, gender);
        }
    }
}