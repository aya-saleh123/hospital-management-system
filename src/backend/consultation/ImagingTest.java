package backend.consultation;

public class ImagingTest extends MedicalTest {
    private static final long serialVersionUID = 1L;

    private static final double PRICE = 400.0;

    ImagingTest(String testId, String name) {
        super(testId, name);
    }

    @Override public TestType getType() { return TestType.IMAGING; }

    @Override public double getPrice() { return PRICE; }

    @Override public String getInstructions() {
        return "Remove metal objects and follow the radiology staff's instructions.";
    }
}
