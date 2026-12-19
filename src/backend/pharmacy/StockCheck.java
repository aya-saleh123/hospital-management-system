package backend.pharmacy;

public record StockCheck(String medicationId, int requested, int available) {

    public boolean isFullyAvailable() { return available >= requested; }

    public boolean isPartiallyAvailable() { return available > 0 && available < requested; }

    public boolean isOutOfStock() { return available <= 0; }

    public int shortfall() { return Math.max(0, requested - available); }
}
