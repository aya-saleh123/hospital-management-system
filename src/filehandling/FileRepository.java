package filehandling;
import backend.hospital.Entity;
import exceptions.DataFileException;
import exceptions.PersistenceException;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/**
 * The ONE class in the whole project that knows how to read/write files.
 * Every entity gets a child class (see Backend.Backend.hospital.data.impl) that only says
 * WHICH file and adds entity-specific searches.
 */
public abstract class FileRepository<T extends Entity> implements Repository<T> {

    private final Path file;
    private final Map<String, T> cache = new LinkedHashMap<>();
    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();

    protected FileRepository(Path file) throws PersistenceException {
        this.file = file;
        load();                                   // read the file once at startup
    }

    // ---------- public API (from Repository) ----------

    @Override
    public void save(T entity) throws PersistenceException {
        Objects.requireNonNull(entity, "entity");
        lock.writeLock().lock();
        try {
            Map<String, T> backup = new LinkedHashMap<>(cache);
            cache.put(entity.getId(), entity);
            try {
                persist();
            } catch (PersistenceException e) {    // saving failed -> undo in memory
                cache.clear();
                cache.putAll(backup);
                throw e;
            }
        } finally {
            lock.writeLock().unlock();
        }
    }

    @Override
    public Optional<T> findById(String id) {
        lock.readLock().lock();
        try { return Optional.ofNullable(cache.get(id)); }
        finally { lock.readLock().unlock(); }
    }

    @Override
    public List<T> findAll() { return query(e -> true); }

    @Override
    public boolean delete(String id) throws PersistenceException {
        lock.writeLock().lock();
        try {
            if (!cache.containsKey(id)) return false;
            Map<String, T> backup = new LinkedHashMap<>(cache);
            cache.remove(id);
            try {
                persist();
            } catch (PersistenceException e) {
                cache.clear();
                cache.putAll(backup);
                throw e;
            }
            return true;
        } finally {
            lock.writeLock().unlock();
        }
    }

    // ---------- helpers for the child classes ----------

    /** Child repositories build their own searches on top of this. */
    protected List<T> query(Predicate<T> filter) {
        lock.readLock().lock();
        try { return cache.values().stream().filter(filter).toList(); }
        finally { lock.readLock().unlock(); }
    }

    /** Next id like INV-0001, INV-0002 ... based on what is already stored. */
    protected String nextId(String prefix) {
        lock.readLock().lock();
        try {
            int max = 0;
            for (String id : cache.keySet()) {
                if (id.startsWith(prefix + "-")) {
                    try { max = Math.max(max, Integer.parseInt(id.substring(prefix.length() + 1))); }
                    catch (NumberFormatException ignored) { }
                }
            }
            return String.format("%s-%04d", prefix, max + 1);
        } finally {
            lock.readLock().unlock();
        }
    }

    // ---------- the actual file work (private, written once) ----------

    private void persist() throws PersistenceException {
        Path tmp = Paths.get(file.toString() + ".tmp");
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            try (ObjectOutputStream out = new ObjectOutputStream(
                    new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                out.writeObject(new LinkedHashMap<>(cache));
            }
            try {
                Files.move(tmp, file, REPLACE_EXISTING, ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new PersistenceException("Could not save " + file.getFileName(), e);
        }
    }

    @SuppressWarnings("unchecked")
    private void load() throws PersistenceException {
        if (!Files.exists(file)) return;          // first run = empty repository
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(Files.newInputStream(file)))) {
            cache.putAll((Map<String, T>) in.readObject());
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            // RuntimeException too: damaged bytes can surface as almost anything while deserializing.
            throw new DataFileException(file, e);
        }
    }
}



