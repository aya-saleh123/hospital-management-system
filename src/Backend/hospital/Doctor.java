package Backend.hospital;

public class Doctor extends Person{
    private String departmentId;
    private String specialty;
    private double consultationFee;
    private int appointmentMinutes;
    private boolean active;

    public Doctor(String id, String name, String phone, String departmentId, String specialty,
                  double consultationFee, int appointmentMinutes, boolean active) {
        super(id, name, phone);
        this.departmentId = validateDepartmentId(departmentId);
        this.specialty = validateSpecialty(specialty);
        this.consultationFee = validateConsultationFee(consultationFee);
        this.appointmentMinutes = validateMinutes(appointmentMinutes);
        this.active = active;
    }


    public String getDepartmentId() { return departmentId; }
    public String getSpecialty() { return specialty; }
    public double getConsultationFee() { return consultationFee; }
    public int getAppointmentMinutes() { return appointmentMinutes; }
    public boolean isActive() { return active; }

    public void setDepartmentId(String id) { this.departmentId = validateDepartmentId(id); }
    public void setSpecialty(String specialty) { this.specialty = validateSpecialty(specialty); }
    public void setConsultationFee(double fee) { this.consultationFee = validateConsultationFee(fee); }
    public void setAppointmentMinutes(int minutes) { this.appointmentMinutes = validateMinutes(minutes); }

    public void activate() {
        if (active) {
            throw new IllegalStateException("Doctor is already active.");
        }
        this.active = true;
    }

    public void deactivate() {
        if (!active) {
            throw new IllegalStateException("Doctor is already inactive.");
        }
        this.active = false;
    }


    public static double parseConsultationFee(String text) {
        String clean = text == null ? "" : text.trim();
        if (!clean.matches("\\d{1,5}(\\.\\d{1,2})?")) {
            throw new IllegalArgumentException(
                    "Fee must be a number like 250 or 250.50 (no spaces, letters or symbols).");
        }
        return validateConsultationFee(Double.parseDouble(clean));
    }

    private static String validateDepartmentId(String id) {
        String clean = id == null ? "" : id.trim();
        if (!clean.matches("[A-Za-z0-9-]{1,20}")) {
            throw new IllegalArgumentException("Department ID is invalid (no spaces or symbols).");
        }
        return clean;
    }

    private static String validateSpecialty(String specialty) {
        String clean = specialty == null ? "" : specialty.trim().replaceAll("\\s+", " ");

        if (clean.length() < 2 || clean.length() > 50) {
            throw new IllegalArgumentException("Specialty must be 2 to 50 characters.");
        }
        if (!clean.matches("[\\p{L}\\p{M}]+( [\\p{L}\\p{M}]+)*")) {
            throw new IllegalArgumentException("Specialty must contain letters only.");
        }
        return clean;
    }

    private static double validateConsultationFee(double fee) {
        if (Double.isNaN(fee) || Double.isInfinite(fee)) {
            throw new IllegalArgumentException("Fee is not a valid number.");
        }
        if (fee <= 0) {
            throw new IllegalArgumentException("Fee must be greater than zero.");
        }
        if (fee > 99999.99) {
            throw new IllegalArgumentException("Fee is too large (max 99999.99).");
        }
        return fee;
    }

    private static int validateMinutes(int minutes) {
        if (minutes < 15 || minutes > 60) {
            throw new IllegalArgumentException("Duration must be 15 to 60 minutes.");
        }
        return minutes;
    }
}
