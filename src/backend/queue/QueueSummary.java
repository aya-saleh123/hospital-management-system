package backend.queue;

public record QueueSummary(int waiting, int called, int inConsultation, int completed, int averageWaitMinutes) {
}
