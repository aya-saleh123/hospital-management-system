package backend.services;

import backend.hospital.Entity;

import java.io.*;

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
