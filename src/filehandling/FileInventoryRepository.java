package filehandling;

import backend.pharmacy.InventoryItem;
import backend.pharmacy.StockStatus;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

public class FileInventoryRepository extends FileRepository<InventoryItem> {
    private static final Path DEFAULT_FILE = Paths.get("data", "inventory.dat");

    public FileInventoryRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileInventoryRepository(Path file) throws PersistenceException { super(file); }

    // No generateId(): the id is derived from the medication (STK-MED-0001), one stock row per medication.

    public Optional<InventoryItem> findByMedication(String medicationId) {
        return findById(InventoryItem.idFor(medicationId));
    }

    /** Low or out of stock - used by the pharmacy table and the dashboard. */
    public List<InventoryItem> findNeedingReorder() {
        return query(i -> i.getStatus() != StockStatus.IN_STOCK);
    }
}
