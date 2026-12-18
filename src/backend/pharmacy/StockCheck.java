package backend.pharmacy;

/**
 * Answer to "can we supply this quantity?". A small read-only value object the GUI can show
 * before the pharmacist presses Dispense.
 */
public record StockCheck(String medicationId, int requested, int available) {

    public boolean isFullyAvailable() { return available >= requested; }

    public boolean isPartiallyAvailable() { return available > 0 && available < requested; }

    public boolean isOutOfStock() { return available <= 0; }

    /** How many units are missing (0 when fully available). */
    public int shortfall() { return Math.max(0, requested - available); }
}
