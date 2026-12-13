package stayhub.model;

import java.util.EnumSet;
import java.util.Set;

/** Platform employee who handles complaints. */
public class SupportAgent extends PlatformStaff {
    public SupportAgent(long id, String name, String email, String phone, String passwordHash, Role role, boolean active) {
        super(id, name, email, phone, passwordHash, role, active);

    }

    @Override public Set<Permission> permissions() { return EnumSet.of(Permission.COMPLAINT_HANDLING); }
}
