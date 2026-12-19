package backend.pharmacy;

public record InventoryRow(Medication medication, InventoryItem stock) {

    public String medicationId() { return medication.getId(); }
    public String name()         { return medication.getName(); }
    public String category()     { return medication.getCategory(); }
    public double unitPrice()    { return medication.getUnitPrice(); }
    public int quantity()        { return stock.getQuantity(); }
    public int reorderLevel()    { return stock.getReorderLevel(); }
    public StockStatus status()  { return stock.getStatus(); }
}
