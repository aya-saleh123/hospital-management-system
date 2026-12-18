package filehandling;
import backend.hospital.Entity;
import exceptions.PersistenceException;

import java.util.List;
import java.util.Optional;
/** The contract. Services depend on THIS, never on a file class. */
public interface Repository<T extends Entity> {
    void save(T entity) throws PersistenceException;      // insert or update
    Optional<T> findById(String id);
    List<T> findAll();
    boolean delete(String id) throws PersistenceException; // false if id not found
}