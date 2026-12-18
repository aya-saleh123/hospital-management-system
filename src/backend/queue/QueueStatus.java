package backend.queue;

/**
 * WAITING -> CALLED -> IN_CONSULTATION -> COMPLETED
 *            CALLED -> NO_RESPONSE -> WAITING (re-queued) or SKIPPED
 *            WAITING / CALLED -> SKIPPED
 */
public enum QueueStatus {
    WAITING,
    CALLED,
    IN_CONSULTATION,
    COMPLETED,
    NO_RESPONSE,
    SKIPPED
}
