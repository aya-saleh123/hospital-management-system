package backend.pharmacy;

import exceptions.PersistenceException;

import java.io.*;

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
