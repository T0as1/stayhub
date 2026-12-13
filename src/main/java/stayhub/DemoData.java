package stayhub;

import stayhub.model.*;
import stayhub.repository.UserRepository;
import stayhub.util.PasswordHasher;

/** Creates the demo users. Passwords must be hashed in Java, so the users are not part of seed.sql. */
public final class DemoData {
    private DemoData() { }

    public static void seedUsers(UserRepository users) {
        if (users.findByEmail("admin@stayhub.test") != null) return;
        String pw = PasswordHasher.hash("Password1");
        users.save(new Admin(0, "Platform Admin", "admin@stayhub.test", "0100000001", pw, Role.ADMIN, true));
        users.save(new SupportAgent(0, "Support Agent", "support@stayhub.test", "0100000002", pw, Role.SUPPORT, true));
        users.save(new HotelManager(0, "Nile View Manager", "manager@stayhub.test", "0100000003", pw, Role.MANAGER, true, 1));
        users.save(new Receptionist(0, "Nile View Receptionist", "reception@stayhub.test", "0100000004", pw, Role.RECEPTIONIST, true, 1));
        users.save(new HousekeepingStaff(0, "Nile View Housekeeping", "housekeeping@stayhub.test", "0100000006", pw, Role.HOUSEKEEPING, true, 1));
        users.save(new Guest(0, "Demo Guest", "guest@stayhub.test", "0100000005", pw, Role.GUEST, true, null));
    }
}
