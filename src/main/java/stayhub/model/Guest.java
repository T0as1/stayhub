package stayhub.model;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

/** A registered customer. */
public class Guest extends User {
    private final String nationalId;

    public Guest(long id, String name, String email, String phone, String passwordHash, Role role, boolean active, String nationalId) {
        super(id, name, email, phone, passwordHash, role, active);
        this.nationalId = nationalId;
    }

    public String getNationalId() { return nationalId; }

    @Override public Set<Permission> permissions() { return EnumSet.of(Permission.BOOKING); }

    /** UC-13: a guest may review only an own, completed stay, with a rating from 1 to 5. */
    public Review writeReview(Reservation reservation, int rating, String comment) {
        if (reservation.getGuestId() != getId()) throw new IllegalArgumentException("A guest can review only their own stay");
        if (reservation.getStatus() != ReservationStatus.COMPLETED) throw new IllegalStateException("Only a completed stay can be reviewed");
        if (rating < 1 || rating > 5) throw new IllegalArgumentException("The rating must be from 1 to 5");
        return new Review(0, reservation.getId(), reservation.getHotelId(), getId(), rating, comment, false, null);
    }

    /** UC-37: a guest may complain only about an own reservation, in 10 to 1,000 characters. */
    public Complaint submitComplaint(Reservation reservation, String text, LocalDateTime now) {
        if (reservation.getGuestId() != getId()) throw new IllegalArgumentException("A guest can complain only about their own reservation");
        String t = text == null ? "" : text.trim();
        if (t.length() < 10 || t.length() > 1000) throw new IllegalArgumentException("The complaint must have 10 to 1,000 characters");
        return new Complaint(0, reservation.getId(), getId(), 0, t, ComplaintStatus.SUBMITTED, null, now);
    }
}
