package stayhub.service;

import stayhub.model.*;
import stayhub.repository.UserRepository;

/**
 * Role-based access and data isolation (CR-2, CON-4, CON-5). It knows the user who is logged in to the window, and the services ask it
 * before they read or change the data of a guest, of a hotel or of the platform. It loads the user again for every check, so an account
 * that was deactivated loses its access at once.
 *
 * The checks start when the window opens. Before that only the program itself uses the services: the console walk-through and the tests.
 */
public class AccessControl {
    private final UserRepository users;
    private volatile boolean enforced;
    private volatile long userId;                        // 0 for a visitor

    public AccessControl(UserRepository users) { this.users = users; }

    /** From now on every check counts, also for a visitor who is not logged in. */
    public void enforce() { enforced = true; }

    public void logIn(long userId) { this.userId = userId; }
    public void logOut() { this.userId = 0; }

    private User current() {
        User user = userId == 0 ? null : users.findById(userId);
        if (user == null || !user.isActive()) throw new SecurityException("Please log in first");
        return user;
    }

    private static void check(boolean allowed) { if (!allowed) throw new SecurityException("You are not allowed to do this"); }

    private static boolean worksAt(User user, long hotelId, Permission permission) { return user.may(permission) && user instanceof HotelStaff && ((HotelStaff) user).worksAt(hotelId); }

    private static boolean owns(User user, long guestId) { return user.may(Permission.BOOKING) && user.getId() == guestId; }

    /** The user that an operation works for is the user who is logged in. */
    void requireSelf(long actorId) { if (enforced) check(current().getId() == actorId); }

    void require(Permission permission) { if (enforced) check(current().may(permission)); }

    /** An employee of the hotel whose role has one of the permissions. */
    void requireStaff(long hotelId, Permission... permissions) {
        if (!enforced) return;
        User user = current();
        boolean allowed = false;
        for (Permission permission : permissions) allowed |= worksAt(user, hotelId, permission);
        check(allowed);
    }

    /** The manager of the hotel or an admin. */
    void requireManagerOrAdmin(long hotelId) {
        if (!enforced) return;
        User user = current();
        check(user.may(Permission.PLATFORM_ADMINISTRATION) || worksAt(user, hotelId, Permission.HOTEL_MANAGEMENT));
    }

    /** The guest who owns the data. */
    void requireGuest(long guestId) { if (enforced) check(owns(current(), guestId)); }

    /** The guest who owns the reservation, or the front desk of its hotel. */
    void requireGuestOrDesk(long guestId, long hotelId) {
        if (!enforced) return;
        User user = current();
        check(owns(user, guestId) || worksAt(user, hotelId, Permission.FRONT_DESK));
    }

    /** The support agent to whom the complaint is assigned. */
    void requireAgentOf(Complaint complaint) {
        if (!enforced) return;
        User user = current();
        check(user.may(Permission.COMPLAINT_HANDLING) && user.getId() == complaint.getAgentId());
    }
}
