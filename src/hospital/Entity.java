package hospital;

public  abstract class Entity implements java.io.Serializable {
    private final String id;

    protected Entity(String id) {
        this.id = id; }

    public String getId() {
        return id; }
}
