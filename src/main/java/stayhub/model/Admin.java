package stayhub.model;

import java.util.EnumSet;
import java.util.Set;

/** Platform administrator. */
public class Admin extends PlatformStaff {
    public Admin(long id, String name, String email, String phone, String passwordHash, Role role, boolean active) {
        super(id, name, email, phone, passwordHash, role, active);

    }

    @Override public Set<Permission> permissions() { return EnumSet.of(Permission.PLATFORM_ADMINISTRATION); }
}
