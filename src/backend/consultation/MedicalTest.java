package backend.consultation;
import backend.hospital.Validations;
import exceptions.InvalidOperationException;
import java.io.Serializable;
import java.time.LocalDateTime;

public abstract class MedicalTest implements Serializable {
    private static final long serialVersionUID = 1L;

    private static final int MAX_NAME = 60;
    private static final int MAX_RESULT = 500;

    private final String testId;
    private final String name;
    private TestStatus status = TestStatus.REQUESTED;
    private String result = "";
    private final LocalDateTime requestedAt = LocalDateTime.now();

    protected MedicalTest(String testId, String name) {
        this.testId = Validations.validateId(testId);              // reuse the team's ID check
        this.name = ClinicalValidation.requireText(name, "Test name", MAX_NAME);
    }

    public abstract TestType getType();

    public abstract double getPrice();

    public abstract String getInstructions();


    public void recordResult(String resultText) {
        String clean = ClinicalValidation.requireText(resultText, "Test result", MAX_RESULT);   // validate first
        changeStatus(TestStatus.RESULT_READY);
        this.result = clean;
    }

    public void cancel() {
        changeStatus(TestStatus.CANCELLED);
    }

    private void changeStatus(TestStatus next) {
        if (!status.canMoveTo(next)) {   // the rule lives in the enum, not here
            throw new InvalidOperationException("A test that is " + status + " cannot become " + next + ".");
        }
        status = next;
    }

    public boolean isFinished() { return status.isFinished(); }

    public String getTestId() { return testId; }
    public String getName() { return name; }
    public TestStatus getStatus() { return status; }
    public String getResult() { return result; }
    public LocalDateTime getRequestedAt() { return requestedAt; }

    @Override
    public String toString() {
        return getType() + ": " + name + " (" + status + ")";
    }
}
