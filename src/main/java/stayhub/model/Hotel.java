package stayhub.model;

/** A hotel registered on the platform (Figure 10.3). Status changes follow Figure 8.4. */
public class Hotel {
    private final long id;
    private String name;
    private String city;
    private String address;
    private int starRating;
    private String description;
    private HotelStatus status;
    private CancellationPolicy policy;

    public Hotel(long id, String name, String city, String address, int starRating, String description, HotelStatus status, CancellationPolicy policy) {
        this.id = id; this.name = name; this.city = city; this.address = address;
        this.starRating = starRating; this.description = description; this.status = status; this.policy = policy;
    }

    public long getId() { return id; }
    public String getName() { return name; }
    public String getCity() { return city; }
    public String getAddress() { return address; }
    public int getStarRating() { return starRating; }
    public String getDescription() { return description; }
    public HotelStatus getStatus() { return status; }
    public CancellationPolicy getPolicy() { return policy; }
    public void setPolicy(CancellationPolicy policy) { this.policy = policy; }

    private void change(HotelStatus from, HotelStatus to) {
        if (status != from) throw new IllegalStateException("Hotel is " + status + ", expected " + from);
        status = to;
    }
    public void approve()   { change(HotelStatus.PENDING, HotelStatus.ACTIVE); }
    public void reject()    { change(HotelStatus.PENDING, HotelStatus.REJECTED); }
    public void suspend()   { change(HotelStatus.ACTIVE, HotelStatus.SUSPENDED); }
    public void reinstate() { change(HotelStatus.SUSPENDED, HotelStatus.ACTIVE); }
    /** Closing needs the caller to have checked that there are no future reservations. */
    public void close() {
        if (status != HotelStatus.ACTIVE && status != HotelStatus.SUSPENDED) throw new IllegalStateException("Only an Active or Suspended hotel can be closed");
        status = HotelStatus.CLOSED;
    }
    public boolean isSearchable() { return status == HotelStatus.ACTIVE; }
}
