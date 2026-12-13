package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;
import stayhub.model.*;

/** Role-based access (CR-2, CON-4): every role answers for its own permissions. */
class PermissionTest {
    private static final String HASH = "x";

    @Test void everyRoleHasExactlyItsOwnPermission() {
        assertEquals(EnumSet.of(Permission.BOOKING), new Guest(1, "G", "g@t.com", "", HASH, Role.GUEST, true, null).permissions());
        assertEquals(EnumSet.of(Permission.FRONT_DESK), new Receptionist(2, "R", "r@t.com", "", HASH, Role.RECEPTIONIST, true, 1).permissions());
        assertEquals(EnumSet.of(Permission.HOUSEKEEPING), new HousekeepingStaff(3, "H", "h@t.com", "", HASH, Role.HOUSEKEEPING, true, 1).permissions());
        assertEquals(EnumSet.of(Permission.HOTEL_MANAGEMENT), new HotelManager(4, "M", "m@t.com", "", HASH, Role.MANAGER, true, 1).permissions());
        assertEquals(EnumSet.of(Permission.COMPLAINT_HANDLING), new SupportAgent(5, "S", "s@t.com", "", HASH, Role.SUPPORT, true).permissions());
        assertEquals(EnumSet.of(Permission.PLATFORM_ADMINISTRATION), new Admin(6, "A", "a@t.com", "", HASH, Role.ADMIN, true).permissions());
    }

    @Test void aUserMayOnlyDoWhatTheRoleAllows() {
        User receptionist = new Receptionist(2, "R", "r@t.com", "", HASH, Role.RECEPTIONIST, true, 1);
        assertTrue(receptionist.may(Permission.FRONT_DESK));
        assertFalse(receptionist.may(Permission.HOTEL_MANAGEMENT));
        assertFalse(receptionist.may(Permission.PLATFORM_ADMINISTRATION));
    }

    @Test void aDeactivatedUserMayDoNothing() {
        User admin = new Admin(6, "A", "a@t.com", "", HASH, Role.ADMIN, false);
        assertFalse(admin.may(Permission.PLATFORM_ADMINISTRATION));
    }

    @Test void hotelStaffBelongToOneHotel() {
        HotelStaff manager = new HotelManager(4, "M", "m@t.com", "", HASH, Role.MANAGER, true, 7);
        assertTrue(manager.worksAt(7));
        assertFalse(manager.worksAt(8));
        assertTrue(manager.isHotelStaff());
        assertFalse(new Admin(6, "A", "a@t.com", "", HASH, Role.ADMIN, true).isHotelStaff());
    }
}
