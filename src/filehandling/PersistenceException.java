package filehandling;

/** Thrown only for REAL failures: file missing/corrupt, disk full, write failed. */
public class PersistenceException extends Exception {
    public PersistenceException(String message, Throwable cause) { super(message, cause); }
}