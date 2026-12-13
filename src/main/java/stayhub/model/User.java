package stayhub.model;

import java.util.Set;
import stayhub.util.PasswordHasher;

/** Abstract base class of every user (Figure 10.2). */
public abstract class User {
    private final long id;
    private String name;
    private final String email;
    private String phone;
    private String passwordHash;
    private final Role role;
    private boolean active;
    protected User(long id, String name, String email, String phone, String passwordHash, Role role, boolean active) {
        this.id = id;
        this.name = name;
        this.email = email;
        this.phone = phone;
        this.passwordHash = passwordHash;
        this.role = role;
        this.active = active;
    }

    public long getId() { return id; }
    public String getName() { return name; }
    public String getEmail() { return email; }
    public String getPhone() { return phone; }
    public String getPasswordHash() { return passwordHash; }
    public Role getRole() { return role; }
    public boolean isActive() { return active; }
    public void setName(String name) { this.name = name; }
    public void setPhone(String phone) { this.phone = phone; }
    public void setActive(boolean active) { this.active = active; }

    /** True if the account is active and the password is correct. Only the hash of the password is stored. */
    public boolean authenticate(String password) {
        return active && passwordHash != null && PasswordHasher.matches(password, passwordHash);
    }

    /** Sets a new password. The user keeps only its hash, so no other class needs to know how passwords are hashed. */
    public void setPassword(String newPassword) {
        this.passwordHash = PasswordHasher.hash(newPassword);
    }

    /** Changes the password after checking the old one. */
    public void changePassword(String oldPassword, String newPassword) {
        if (!authenticate(oldPassword)) throw new IllegalArgumentException("Current password is wrong");
        setPassword(newPassword);
    }

    /** The permissions of this role. Every concrete role answers for itself. */
    public abstract Set<Permission> permissions();

    /** True if this user is active and the role includes the permission. */
    public boolean may(Permission permission) { return active && permissions().contains(permission); }

    public void updateProfile(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }

}
