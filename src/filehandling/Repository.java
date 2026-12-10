package filehandling;
import java.util.List;
import java.util.Optional;

public interface Repository<T> {
        void save(T entity) throws PersistenceException;      // insert or update
        Optional<T> findById(String id);
        List<T> findAll();
        boolean delete(String id) throws PersistenceException; // false if id not found
    }

