package stayhub.model;

/** Abstract employee of the platform. */
public abstract class PlatformStaff extends Staff {
    protected PlatformStaff(long id, String name, String email, String phone, String passwordHash, Role role, boolean active) {
        super(id, name, email, phone, passwordHash, role, active);

    }

    @Override public boolean isHotelStaff() { return false; }

}
