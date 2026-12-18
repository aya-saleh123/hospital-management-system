package backend.queue;

/** Numbers for the queue cards (Waiting / Called / In Consultation / Avg. Wait). */
public record QueueSummary(int waiting, int called, int inConsultation, int completed, int averageWaitMinutes) {
}
