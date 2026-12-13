package stayhub.model;

/** Abstract employee of exactly one hotel. */
public abstract class HotelStaff extends Staff {
    private final long hotelId;
    protected HotelStaff(long id, String name, String email, String phone, String passwordHash, Role role, boolean active, long hotelId) {
        super(id, name, email, phone, passwordHash, role, active);
        this.hotelId = hotelId;
    }

    public long getHotelId() { return hotelId; }
    @Override public boolean isHotelStaff() { return true; }
    public boolean worksAt(long hotelId) { return this.hotelId == hotelId; }

}
