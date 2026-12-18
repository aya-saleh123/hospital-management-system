package backend.hospital;

import exceptions.InvalidOperationException;

import static backend.hospital.Validations.*;

public class Doctor extends Person{
    /** Fixed to the value of the first released version, so existing data files still load. */
    private static final long serialVersionUID = 1014001675707790823L;

    private String departmentId;
    private String specialty;
    private double consultationFee;
    private int appointmentMinutes;
    private boolean active;
    public static final String ID_PREFIX = "D";

    public Doctor(String id, String name, String phone, String departmentId, String specialty,
                  double consultationFee, int appointmentMinutes, boolean active) {
        super(id, name, phone);
        this.departmentId = validateId(departmentId);
        this.specialty = validateName(specialty);
        this.consultationFee = validateFee(consultationFee);
        this.appointmentMinutes = validateMinutes(appointmentMinutes);
        this.active = active;
    }


    public String getDepartmentId() { return departmentId; }
    public String getSpecialty() { return specialty; }
    public double getConsultationFee() { return consultationFee; }
    public int getAppointmentMinutes() { return appointmentMinutes; }
    public boolean isActive() { return active; }

    public void setDepartmentId(String id) { this.departmentId = validateId(id); }
    public void setSpecialty(String specialty) { this.specialty = validateName(specialty); }
    public void setConsultationFee(double fee) { this.consultationFee = validateFee(fee); }
    public void setAppointmentMinutes(int minutes) { this.appointmentMinutes = validateMinutes(minutes); }

    public void activate() {
        if (active) {
            throw new InvalidOperationException("Doctor is already active.");
        }
        this.active = true;
    }

    public void deactivate() {
        if (!active) {
            throw new InvalidOperationException("Doctor is already inactive.");
        }
        this.active = false;
    }




}
