package stayhub.model;

/** A facility such as WiFi or a pool. */
public class Amenity {
    private final long id;
    private final String name;
    public Amenity(long id, String name) {
        this.id = id;
        this.name = name;
    }

    public long getId() { return id; }
    public String getName() { return name; }
}
