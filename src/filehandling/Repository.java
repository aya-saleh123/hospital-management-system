package filehandling;
import backend.hospital.Entity;
import exceptions.PersistenceException;

import java.util.List;
import java.util.Optional;
public interface Repository<T extends Entity> {
    void save(T entity) throws PersistenceException;
    Optional<T> findById(String id);
    List<T> findAll();
    boolean delete(String id) throws PersistenceException;
}