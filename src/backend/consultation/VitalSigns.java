package backend.consultation;

import exceptions.ValidationException;

import java.io.Serializable;

public final class VitalSigns implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final int MIN_SYSTOLIC = 50,  MAX_SYSTOLIC = 260;    // mmHg (upper number)
    public static final int MIN_DIASTOLIC = 30, MAX_DIASTOLIC = 160;   // mmHg (lower number)
    public static final int MIN_HEART_RATE = 20, MAX_HEART_RATE = 250; // beats per minute
    public static final double MIN_TEMPERATURE = 30.0, MAX_TEMPERATURE = 45.0; // degrees Celsius
    public static final int MIN_OXYGEN = 50, MAX_OXYGEN = 100;         // SpO2 percent

    private final int systolic;
    private final int diastolic;
    private final int heartRate;
    private final double temperature;
    private final int oxygen;

    public VitalSigns(int systolic, int diastolic, int heartRate, double temperature, int oxygen) {
        this.systolic = ClinicalValidation.requireInRange(systolic, "Systolic pressure", MIN_SYSTOLIC, MAX_SYSTOLIC);
        this.diastolic = ClinicalValidation.requireInRange(diastolic, "Diastolic pressure", MIN_DIASTOLIC, MAX_DIASTOLIC);
        if (this.diastolic >= this.systolic) {
            throw new ValidationException("Diastolic pressure must be lower than systolic pressure.");
        }
        this.heartRate = ClinicalValidation.requireInRange(heartRate, "Heart rate", MIN_HEART_RATE, MAX_HEART_RATE);
        this.temperature = ClinicalValidation.requireInRange(temperature, "Temperature", MIN_TEMPERATURE, MAX_TEMPERATURE);
        this.oxygen = ClinicalValidation.requireInRange(oxygen, "Oxygen saturation", MIN_OXYGEN, MAX_OXYGEN);
    }

    public int getSystolic() { return systolic; }
    public int getDiastolic() { return diastolic; }
    public int getHeartRate() { return heartRate; }
    public double getTemperature() { return temperature; }
    public int getOxygen() { return oxygen; }

    public String getBloodPressure() {
        return systolic + "/" + diastolic;
    }

    @Override
    public String toString() {
        return "BP " + getBloodPressure() + " mmHg, HR " + heartRate + " bpm, "
                + temperature + " C, SpO2 " + oxygen + "%";
    }
}
