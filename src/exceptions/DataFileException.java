package exceptions;

import java.nio.file.Path;

/** A data file exists but cannot be read (damaged, or written by an incompatible version). */
public class DataFileException extends PersistenceException {
    private final transient Path file;

    public DataFileException(Path file, Throwable cause) {
        super("Data file unreadable: " + file.getFileName(), cause);
        this.file = file;
    }

    public Path getFile() { return file; }
}