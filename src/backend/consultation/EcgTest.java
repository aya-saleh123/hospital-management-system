package backend.consultation;

public class EcgTest extends MedicalTest {
    private static final long serialVersionUID = 1L;

    private static final double PRICE = 450.0;

    EcgTest(String testId, String name) {
        super(testId, name);
    }

    @Override public TestType getType() { return TestType.ECG; }

    @Override public double getPrice() { return PRICE; }

    @Override public String getInstructions() {
        return "Rest quietly for a few minutes before the test. No other preparation.";
    }
}
