package stayhub.model;

/** Abstract employee (hotel or platform). */
public abstract class Staff extends User {
    protected Staff(long id, String name, String email, String phone, String passwordHash, Role role, boolean active) {
        super(id, name, email, phone, passwordHash, role, active);

    }

    public abstract boolean isHotelStaff();

}
