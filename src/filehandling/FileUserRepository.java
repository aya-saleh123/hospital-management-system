package filehandling;

import backend.hospital.User;
import exceptions.PersistenceException;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;

public class FileUserRepository extends FileRepository<User> {
    private static final Path DEFAULT_FILE = Paths.get("data", "users.dat");

    public FileUserRepository() throws PersistenceException { this(DEFAULT_FILE); }

    public FileUserRepository(Path file) throws PersistenceException { super(file); }


    public String generateId() { return nextId(User.ID_PREFIX); }

    public Optional<User> findByUsername(String username) {
        String name = username == null ? "" : username.trim();
        return query(u -> u.getUsername().equalsIgnoreCase(name)).stream().findFirst();
    }
}
