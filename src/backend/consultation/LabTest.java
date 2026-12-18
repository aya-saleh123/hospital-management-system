package backend.consultation;

public class LabTest extends MedicalTest {
    private static final long serialVersionUID = 1L;

    private static final double PRICE = 120.0;

    LabTest(String testId, String name) {
        super(testId, name);
    }

    @Override public TestType getType() { return TestType.LAB; }

    @Override public double getPrice() { return PRICE; }

    @Override public String getInstructions() {
        return "Follow the lab's sampling instructions (fasting may be required).";
    }
}
