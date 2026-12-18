package backend.services;

import backend.hospital.Entity;

import java.io.*;

/**
 * Makes a deep copy of an entity.
 *
 * Services change the COPY and hand it to the repository. The repository only swaps the copy in
 * after the file was saved successfully, so a failed save can never leave a half-changed object
 * in memory (Scenario 2 - "an operation fails after some processing").
 */
public final class EntityCopier {

    private EntityCopier() { }

    @SuppressWarnings("unchecked")
    public static <T extends Entity> T copyOf(T entity) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
                out.writeObject(entity);
            }
            try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                return (T) in.readObject();
            }
        } catch (IOException | ClassNotFoundException e) {
            throw new IllegalStateException("Could not copy " + entity.getClass().getSimpleName()
                    + " (is every field Serializable?)", e);
        }
    }
}
