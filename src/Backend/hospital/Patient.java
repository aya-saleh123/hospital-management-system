package Backend.hospital;

import java.time.LocalDate;

public class Patient extends Person {
    private String address;
    private String emergencyContact;
    private LocalDate dateOfBirth;
    private boolean active;

    private Patient(String id, String name, String phone, String address,
                    String emergencyContact, LocalDate dateOfBirth, boolean active) {
        super(id, name, phone);
        this.address = validateAddress(address);
        this.emergencyContact = validatePhone(emergencyContact);
        this.dateOfBirth = validateDateOfBirth(dateOfBirth);
        this.active = active;
    }

    public String getAddress() { return address; }
    public String getEmergencyContact() { return emergencyContact; }
    public LocalDate getDateOfBirth() { return dateOfBirth; }
    public boolean isActive() { return active; }

    public void setAddress(String address) { this.address = validateAddress(address); }
    public void setEmergencyContact(String contact) { this.emergencyContact = validatePhone(contact); }
    public void setDateOfBirth(LocalDate date) { this.dateOfBirth = validateDateOfBirth(date); }

    public void activate() {
        if (active) throw new IllegalStateException("Patient is already active.");
        active = true;
    }

    public void deactivate() {
        if (!active) throw new IllegalStateException("Patient is already inactive.");
        active = false;
    }

    private static String validateAddress(String address) {
        String clean = address == null ? "" : address.trim().replaceAll("\\s+", " ");
        if (clean.length() < 5 || clean.length() > 100) {
            throw new IllegalArgumentException("Address must be 5 to 100 characters.");
        }
        if (!clean.matches("[\\p{L}\\p{M}\\p{N} ,،./-]+")) {
            throw new IllegalArgumentException("Address has invalid characters.");
        }
        return clean;
    }

    private static LocalDate validateDateOfBirth(LocalDate date) {
        LocalDate today = LocalDate.now();
        if (date == null || date.isAfter(today) || date.isBefore(today.minusYears(130))) {
            throw new IllegalArgumentException("Date of birth is invalid.");
        }
        return date;
    }

    // Builder(creationaaaaaaaaaaaaaaal)
    public static class Builder {
        private String id, name, phone, address, emergencyContact;
        private LocalDate dateOfBirth;
        private boolean active = true;

        public Builder id(String id) { this.id = id; return this; }
        public Builder name(String name) { this.name = name; return this; }
        public Builder phone(String phone) { this.phone = phone; return this; }
        public Builder address(String address) { this.address = address; return this; }
        public Builder emergencyContact(String contact) { this.emergencyContact = contact; return this; }
        public Builder dateOfBirth(LocalDate date) { this.dateOfBirth = date; return this; }
        public Builder active(boolean active) { this.active = active; return this; }

        public Patient build() {
            return new Patient(id, name, phone, address, emergencyContact, dateOfBirth, active);
        }
    }
}