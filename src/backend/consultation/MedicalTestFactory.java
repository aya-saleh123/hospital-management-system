package backend.consultation;

import exceptions.ValidationException;


public final class MedicalTestFactory {

    private MedicalTestFactory() { }

    public static MedicalTest create(TestType type, String testId, String name) {
        if (type == null) {
            throw new ValidationException("Test type is required.");
        }
        if (type == TestType.LAB) {
            return new LabTest(testId, name);
        }
        if (type == TestType.IMAGING) {
            return new ImagingTest(testId, name);
        }
        if (type == TestType.ECG) {
            return new EcgTest(testId, name);
        }
        throw new ValidationException("Unsupported test type: " + type);
    }
}
