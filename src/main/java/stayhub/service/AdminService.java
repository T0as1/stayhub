package stayhub.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.function.Consumer;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.HotelRepository;
import stayhub.repository.RoomRepository;
import stayhub.repository.UserRepository;

/** Administration of the platform (UC-31, UC-33, UC-34 and UC-36). */
public class AdminService {
    private final AccessControl access;
    private final HotelRepository hotels;
    private final RoomRepository rooms;
    private final UserRepository users;
    private final PlatformSettings settings;
    private final NotificationService notifier;
    private final AuditLog audit;

    public AdminService(AccessControl access, HotelRepository hotels, RoomRepository rooms, UserRepository users, PlatformSettings settings, NotificationService notifier, AuditLog audit) {
        this.access = access; this.hotels = hotels; this.rooms = rooms; this.users = users; this.settings = settings; this.notifier = notifier; this.audit = audit;
    }

    private void require(long adminId) {
        access.requireSelf(adminId);
        User user = users.findById(adminId);
        if (user == null || !user.may(Permission.PLATFORM_ADMINISTRATION)) throw new SecurityException("Only an administrator may do this");
    }

    private static void requireText(String text, String message) { if (text == null || text.isBlank()) throw new IllegalArgumentException(message); }

    /** UC-31: the hotels with the given status, or all hotels if the status is null. */
    public List<Hotel> findHotels(HotelStatus status) {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return hotels.findByStatus(status);
    }

    /** UC-31: stores a new hotel with status Pending. */
    public Hotel createHotel(long adminId, Hotel hotel) {
        require(adminId);
        requireText(hotel.getName(), "Name is required");
        requireText(hotel.getCity(), "City is required");
        if (hotel.getStarRating() < 1 || hotel.getStarRating() > 5) throw new IllegalArgumentException("The star rating must be 1 to 5");
        Hotel saved = hotels.save(new Hotel(0, hotel.getName().trim(), hotel.getCity().trim(), hotel.getAddress(), hotel.getStarRating(), hotel.getDescription(), HotelStatus.PENDING,
                hotel.getPolicy() == null ? new FlexiblePolicy() : hotel.getPolicy()));
        audit.record(adminId, "Hotel created: " + saved.getName(), "hotel:" + saved.getId());
        return saved;
    }

    /** One decision about a hotel: the hotel checks its status rules, then the status is saved, logged and sent to the managers. */
    private void decide(long adminId, long hotelId, Consumer<Hotel> change, String decision, String reason) {
        require(adminId);
        Hotel hotel = hotels.findById(hotelId);
        if (hotel == null) throw new IllegalArgumentException("Unknown hotel " + hotelId);
        HotelStatus before = hotel.getStatus();
        change.accept(hotel);
        if (!hotels.update(hotel, before)) throw new IllegalStateException(hotel.getStatus() == HotelStatus.CLOSED ? "The hotel has current or future reservations and cannot be closed" : "The hotel was changed by someone else, please try again");
        String because = reason == null ? "" : ": " + reason.trim();
        audit.record(adminId, "Hotel " + decision + because, "hotel:" + hotelId);
        for (User user : users.findStaff(hotelId)) if (user.getRole() == Role.MANAGER && user.isActive()) notifier.sendMessage(user.getId(), hotel.getName() + " was " + decision + because);
    }

    /** UC-31: activates a Pending hotel that has at least one room type and one room. */
    public void approveHotel(long adminId, long hotelId) {
        decide(adminId, hotelId, hotel -> {
            hotel.approve();
            if (hotels.findRoomTypes(hotelId).isEmpty() || rooms.countActive(hotelId) == 0) throw new IllegalStateException("The hotel needs at least one room type and one room first");
        }, "approved", null);
    }

    /** UC-31: rejects a Pending hotel. */
    public void rejectHotel(long adminId, long hotelId, String reason) {
        requireText(reason, "Enter a reason for the manager");
        decide(adminId, hotelId, Hotel::reject, "rejected", reason);
    }

    /** UC-31: hides an Active hotel from search. */
    public void suspendHotel(long adminId, long hotelId, String reason) {
        requireText(reason, "Enter a reason for the manager");
        decide(adminId, hotelId, Hotel::suspend, "suspended", reason);
    }

    /** UC-31: makes a Suspended hotel Active again. */
    public void reinstateHotel(long adminId, long hotelId) { decide(adminId, hotelId, Hotel::reinstate, "reinstated", null); }

    /** UC-31: closes a hotel that has no future reservations. */
    public void closeHotel(long adminId, long hotelId) { decide(adminId, hotelId, Hotel::close, "closed", null); }

    /** UC-33: all reviews, newest first. */
    public List<Review> findReviews() {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return hotels.findReviews(0);
    }

    /** UC-33: hides or shows a review. Hiding needs a reason. The review is never deleted. */
    public void setReviewHidden(long adminId, long reviewId, boolean hidden, String reason) {
        require(adminId);
        Review review = hotels.findReview(reviewId);
        if (review == null) throw new IllegalArgumentException("The review no longer exists");
        if (hidden) { requireText(reason, "Enter a reason for hiding the review"); review.hide(); } else review.show();
        hotels.saveReview(review);
        audit.record(adminId, (hidden ? "Review hidden" : "Review shown again") + (reason == null || reason.isBlank() ? "" : ": " + reason.trim()), "review:" + reviewId);
    }

    /** UC-34: the current rates. */
    public PlatformSettings getSettings() {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return settings;
    }

    /** UC-34: validates and saves the tax and commission rates. */
    public void updateSettings(long adminId, BigDecimal taxRate, BigDecimal commissionRate) {
        require(adminId);
        BigDecimal tax = rate(taxRate, "The tax rate"), commission = rate(commissionRate, "The commission rate");
        String old = settings.getTaxRate() + " / " + settings.getCommissionRate();
        hotels.saveSettings(new PlatformSettings(tax, commission));
        settings.setRates(tax, commission);                                  // the invoice and report services use this object
        audit.record(adminId, "Tax / commission changed from " + old + " to " + tax + " / " + commission, "settings");
    }

    private static BigDecimal rate(BigDecimal percent, String name) {
        if (percent == null || percent.signum() < 0 || percent.compareTo(BigDecimal.valueOf(100)) > 0) throw new IllegalArgumentException(name + " must be a number from 0 to 100");
        return percent.setScale(2, RoundingMode.HALF_UP);
    }

    /** UC-36: the audit entries that match the filter, newest first. */
    public List<AuditLogEntry> findAuditEntries(String text, LocalDate from, LocalDate to) {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return audit.find(text, from, to);
    }
}
