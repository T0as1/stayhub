package stayhub.model;

import java.util.EnumSet;
import java.util.Set;

/** Front desk employee. */
public class Receptionist extends HotelStaff {
    public Receptionist(long id, String name, String email, String phone, String passwordHash, Role role, boolean active, long hotelId) {
        super(id, name, email, phone, passwordHash, role, active, hotelId);

    }

    @Override public Set<Permission> permissions() { return EnumSet.of(Permission.FRONT_DESK); }
}
