package backend.queue;

import exceptions.ValidationException;

public enum QueuePriority {
    NORMAL(0, "Normal"),
    HIGH(1, "High"),
    URGENT(2, "Urgent");

    private final int level;
    private final String label;

    QueuePriority(int level, String label) {
        this.level = level;
        this.label = label;
    }

    public int getLevel() {
        return level;
    }

    public String getLabel() {
        return label;
    }

    public static QueuePriority fromLevel(int level) {
        for (QueuePriority priority : values()) {
            if (priority.level == level) {
                return priority;
            }
        }
        throw new ValidationException("Priority must be 0 (Normal), 1 (High) or 2 (Urgent).");
    }
}
