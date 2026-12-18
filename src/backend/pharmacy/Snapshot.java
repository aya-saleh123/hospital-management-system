package backend.pharmacy;

import exceptions.PersistenceException;

import java.io.*;

/**
 * Makes an independent copy of any Serializable entity.
 * Why: FileRepository.findById() returns the SAME object that sits in its cache, so changing it
 * "in place" and then failing to save leaves a half-changed object behind. Services here change
 * the COPY and save the copy; if saving fails the original is still untouched (copy-on-write).
 */
public final class Snapshot {

    private Snapshot() { }

    @SuppressWarnings("unchecked")
    public static <T extends Serializable> T of(T original) throws PersistenceException {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(original);
            }
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return (T) in.readObject();
            }
        } catch (IOException | ClassNotFoundException e) {
            throw new PersistenceException("Could not prepare the operation.", e);
        }
    }
}
