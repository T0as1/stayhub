package stayhub.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.UserRepository;
import java.util.List;

/** Registration, login and password reset (UC-01 to UC-04). */
public class AccountService {
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PASSWORD = Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d).{8,}$");     // 8+ characters, a letter and a digit
    private record ResetToken(long userId, LocalDateTime expires) { }

    private final AccessControl access;
    private final UserRepository users;
    private final NotificationService notifier;
    private final AuditLog audit;
    private final Clock clock;
    private final Map<String, ResetToken> resetTokens = new ConcurrentHashMap<>();

    public AccountService(AccessControl access, UserRepository users, NotificationService notifier, AuditLog audit, Clock clock) {
        this.access = access; this.users = users; this.notifier = notifier; this.audit = audit; this.clock = clock;
    }

    /** The rules that every new account follows, also the guest record of a walk-in (UC-21). */
    static void requireNameAndEmail(RegistrationForm form) {
        if (form.name() == null || form.name().isBlank()) throw new IllegalArgumentException("Name is required");
        if (form.email() == null || !EMAIL.matcher(form.email()).matches()) throw new IllegalArgumentException("Email is not valid");
    }

    public Guest register(RegistrationForm form) {
        requireNameAndEmail(form);
        if (form.password() == null || !PASSWORD.matcher(form.password()).matches()) throw new IllegalArgumentException("Password needs 8 characters with a letter and a digit");
        if (users.findByEmail(form.email()) != null) throw new IllegalArgumentException("This email is already registered");
        Guest g = new Guest(0, form.name().trim(), form.email().trim(), form.phone(), null, Role.GUEST, true, null);
        g.setPassword(form.password());
        g = (Guest) users.save(g);
        audit.record(g.getId(), "Account registered", "user:" + g.getId());
        return g;
    }

    /** The message is the same for a wrong email and a wrong password, so nobody can discover which emails exist. */
    public User login(String email, String password) {
        User u = email == null ? null : users.findByEmail(email);
        if (u == null || !u.authenticate(password)) throw new IllegalArgumentException("Email or password incorrect");
        return u;
    }

    /** UC-03 step 1-2. Always behaves the same, whether or not the email exists. */
    public void resetPassword(String email) {
        User u = email == null ? null : users.findByEmail(email);
        if (u == null || !u.isActive()) return;
        String token = UUID.randomUUID().toString();
        resetTokens.put(token, new ResetToken(u.getId(), LocalDateTime.now(clock).plusMinutes(30)));
        notifier.sendMessage(u.getId(), "Password reset link: stayhub://reset?token=" + token + " (valid 30 minutes)");
    }

    /** UC-03 steps 3-4: the token works once and for 30 minutes. */
    public void completeReset(String token, String newPassword) {
        ResetToken t = token == null ? null : resetTokens.get(token);
        if (t == null || LocalDateTime.now(clock).isAfter(t.expires())) throw new IllegalArgumentException("The reset link is invalid or expired");
        if (newPassword == null || !PASSWORD.matcher(newPassword).matches()) throw new IllegalArgumentException("Password needs 8 characters with a letter and a digit");
        if (!resetTokens.remove(token, t)) throw new IllegalArgumentException("The reset link is invalid or expired");   // a refused password does not use up the link
        User u = users.findById(t.userId());
        u.setPassword(newPassword);
        users.save(u);
        audit.record(u.getId(), "Password reset", "user:" + u.getId());
    }

    public void updateProfile(long userId, String name, String phone) {
        access.requireSelf(userId);
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required");
        User u = users.findById(userId);
        u.updateProfile(name.trim(), phone);
        users.save(u);
        audit.record(userId, "Profile updated", "user:" + userId);
    }

    /** UC-04: changes the password after checking the current one. */
    public void changePassword(long userId, String oldPassword, String newPassword) {
        access.requireSelf(userId);
        if (newPassword == null || !PASSWORD.matcher(newPassword).matches()) throw new IllegalArgumentException("Password needs 8 characters with a letter and a digit");
        User u = users.findById(userId);
        u.changePassword(oldPassword, newPassword);
        users.save(u);
        audit.record(userId, "Password changed", "user:" + userId);
    }

    /** UC-28 and UC-32: creates a staff account; a manager may create only receptionists and housekeeping staff of the own hotel. */
    public User createStaff(long actorId, RegistrationForm form, Role role, long hotelId) {
        access.requireSelf(actorId);
        User actor = users.findById(actorId);
        if (!mayManage(actor, role, hotelId)) throw new SecurityException("You are not allowed to create this account");
        if (role == Role.GUEST) throw new IllegalArgumentException("A guest registers without help");
        requireNameAndEmail(form);
        if (form.password() == null || !PASSWORD.matcher(form.password()).matches()) throw new IllegalArgumentException("Password needs 8 characters with a letter and a digit");
        if (users.findByEmail(form.email().trim()) != null) throw new IllegalArgumentException("This email is already registered");
        boolean hotelRole = role == Role.MANAGER || role == Role.RECEPTIONIST || role == Role.HOUSEKEEPING;
        if (hotelRole && hotelId == 0) throw new IllegalArgumentException("Choose the hotel of this account");
        String name = form.name().trim(), email = form.email().trim(), phone = form.phone();
        User user;
        switch (role) {
            case MANAGER:      user = new HotelManager(0, name, email, phone, null, role, true, hotelId); break;
            case RECEPTIONIST: user = new Receptionist(0, name, email, phone, null, role, true, hotelId); break;
            case HOUSEKEEPING: user = new HousekeepingStaff(0, name, email, phone, null, role, true, hotelId); break;
            case SUPPORT:      user = new SupportAgent(0, name, email, phone, null, role, true); break;
            default:           user = new Admin(0, name, email, phone, null, role, true);
        }
        user.setPassword(form.password());
        user = users.save(user);
        audit.record(actorId, "Staff account created: " + role, "user:" + user.getId());
        return user;
    }

    /** An admin manages every account, and a manager only the receptionists and the housekeeping staff of the own hotel. */
    private static boolean mayManage(User actor, Role role, long hotelId) {
        if (actor == null) return false;
        if (actor.may(Permission.PLATFORM_ADMINISTRATION)) return true;
        return actor.may(Permission.HOTEL_MANAGEMENT) && ((HotelStaff) actor).worksAt(hotelId) && (role == Role.RECEPTIONIST || role == Role.HOUSEKEEPING);
    }

    /** UC-28 and UC-32: activates or deactivates an account, but never the own account or the last active admin. */
    public void setActive(long actorId, long userId, boolean active) {
        access.requireSelf(actorId);
        User user = users.findById(userId);
        if (user == null) throw new IllegalArgumentException("Unknown user " + userId);
        if (actorId == userId) throw new IllegalArgumentException("You cannot change your own account");
        if (!mayManage(users.findById(actorId), user.getRole(), user instanceof HotelStaff ? ((HotelStaff) user).getHotelId() : 0)) throw new SecurityException("You are not allowed to change this account");
        if (!active && user.getRole() == Role.ADMIN && users.findByRole(Role.ADMIN).stream().noneMatch(other -> other.isActive() && other.getId() != userId)) throw new IllegalStateException("The last active admin cannot be deactivated");
        user.setActive(active);
        users.save(user);
        audit.record(actorId, active ? "Account activated" : "Account deactivated", "user:" + userId);
    }

    /** UC-32: the users whose name, email or role contains the text. */
    public List<User> findUsers(String text) {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return users.search(text);
    }

    /** UC-28: the staff accounts of a hotel. */
    public List<User> findStaff(long hotelId) {
        access.requireManagerOrAdmin(hotelId);
        return users.findStaff(hotelId);
    }
}
