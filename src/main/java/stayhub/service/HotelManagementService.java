package stayhub.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import stayhub.model.*;
import stayhub.repository.AuditLog;
import stayhub.repository.HotelRepository;
import stayhub.repository.RoomRepository;
import stayhub.repository.UserRepository;

/** Configuration of one hotel by its manager (UC-24 to UC-27 and UC-30). */
public class HotelManagementService {
    private final AccessControl access;
    private final HotelRepository hotels;
    private final RoomRepository rooms;
    private final UserRepository users;
    private final NotificationService notifier;
    private final AuditLog audit;

    public HotelManagementService(AccessControl access, HotelRepository hotels, RoomRepository rooms, UserRepository users, NotificationService notifier, AuditLog audit) {
        this.access = access; this.hotels = hotels; this.rooms = rooms; this.users = users; this.notifier = notifier; this.audit = audit;
    }

    /** Every operation of a manager starts here: the role must allow it, and a manager acts only on the own hotel. */
    private void require(long managerId, long hotelId) {
        access.requireSelf(managerId);
        User user = users.findById(managerId);
        if (user == null || !user.may(Permission.HOTEL_MANAGEMENT) || !(user instanceof HotelStaff) || !((HotelStaff) user).worksAt(hotelId)) throw new SecurityException("You are not allowed to do this for this hotel");
    }

    private static void check(boolean rule, String message) { if (!rule) throw new IllegalArgumentException(message); }

    private RoomType findRoomType(long hotelId, long roomTypeId) {
        return hotels.findRoomTypes(hotelId).stream().filter(type -> type.getId() == roomTypeId).findFirst().orElseThrow(() -> new IllegalArgumentException("Choose a room type of the hotel"));
    }

    /** The hotel with its cancellation policy. */
    public Hotel findHotel(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return hotels.findById(hotelId);
    }

    /** UC-24: the room types with their base price. */
    public List<RoomType> findRoomTypes(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return hotels.findRoomTypes(hotelId);
    }

    /** UC-24: every room of the hotel, also the rooms that are out of use. */
    public List<Room> findRooms(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return rooms.findByHotel(hotelId);
    }

    /** UC-24: the seasons of a room type with their prices. */
    public Map<DateRange, BigDecimal> findSeasonalRates(long roomTypeId) {
        access.requireStaff(hotels.findHotelIdOf(roomTypeId), Permission.HOTEL_MANAGEMENT);
        return hotels.findSeasonalRates(roomTypeId);
    }

    /** UC-25: every extra service of the hotel, also the inactive ones. */
    public List<ExtraService> findServices(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return hotels.findServices(hotelId);
    }

    /** UC-26: every promotion of the hotel. */
    public List<Promotion> findPromotions(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return hotels.findPromotions(hotelId);
    }

    /** UC-24: adds or changes a room type. */
    public RoomType saveRoomType(long managerId, RoomType type) {
        require(managerId, type.getHotelId());
        check(type.getName() != null && !type.getName().isBlank(), "Name is required");
        check(type.getCapacity() >= 1, "A room needs space for at least 1 guest");
        check(type.getBasePrice() != null && type.getBasePrice().signum() > 0, "The price must be more than 0");
        if (type.getId() != 0) findRoomType(type.getHotelId(), type.getId());
        type.setName(type.getName().trim());
        check(hotels.findRoomTypes(type.getHotelId()).stream().noneMatch(other -> other.getId() != type.getId() && other.getName().equalsIgnoreCase(type.getName())), "The hotel already has a room type with this name");
        RoomType saved = hotels.saveRoomType(type);
        audit.record(managerId, "Room type saved: " + saved.getName(), "roomType:" + saved.getId());
        return saved;
    }

    /** UC-24: adds a room, or changes its number and floor and puts it in use again. The type of an existing room cannot change. */
    public Room saveRoom(long managerId, Room room) {
        require(managerId, room.getHotelId());
        check(room.getNumber() != null && !room.getNumber().isBlank(), "The room number is required");
        String number = room.getNumber().trim();
        findRoomType(room.getHotelId(), room.getRoomTypeId());
        List<Room> all = rooms.findByHotel(room.getHotelId());
        check(all.stream().noneMatch(other -> other.getId() != room.getId() && other.getNumber().equalsIgnoreCase(number)), "The hotel already has a room with this number");
        if (room.getId() != 0) {
            Room stored = all.stream().filter(other -> other.getId() == room.getId()).findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown room " + room.getId()));
            check(stored.getRoomTypeId() == room.getRoomTypeId(), "The type of a room cannot be changed. Deactivate the room and add a new one.");
            if (stored.isActive() && !room.isActive()) deactivateRoom(managerId, room.getId());
        }
        Room saved = rooms.save(new Room(room.getId(), room.getHotelId(), room.getRoomTypeId(), number, room.getFloor(), room.getCleaningStatus(), room.isOccupied(), room.isActive()));
        audit.record(managerId, "Room saved: " + number, "room:" + saved.getId());
        return saved;
    }

    /** UC-24: takes a room with no future reservations out of use. */
    public void deactivateRoom(long managerId, long roomId) {
        Room room = rooms.findById(roomId);
        check(room != null, "Unknown room " + roomId);
        require(managerId, room.getHotelId());
        if (!rooms.deactivate(roomId)) throw new IllegalStateException("Room " + room.getNumber() + " has a current or future reservation");
        audit.record(managerId, "Room deactivated: " + room.getNumber(), "room:" + roomId);
    }

    /** UC-24: sets the price of a room type for a season that overlaps no other season. */
    public void setSeasonalRate(long managerId, long roomTypeId, DateRange season, BigDecimal price) {
        User manager = users.findById(managerId);
        long hotelId = manager instanceof HotelStaff ? ((HotelStaff) manager).getHotelId() : 0;
        require(managerId, hotelId);
        RoomType type = findRoomType(hotelId, roomTypeId);                   // a type of another hotel is refused
        check(price != null && price.signum() > 0, "The price must be more than 0");
        hotels.saveSeasonalRate(roomTypeId, season, price);
        audit.record(managerId, "Seasonal rate set: " + type.getName() + " " + season.checkIn() + " to " + season.checkOut().minusDays(1), "roomType:" + roomTypeId);
    }

    /** UC-24: the open maintenance issues of the hotel. */
    public List<MaintenanceIssue> findOpenIssues(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return rooms.findOpenIssues(hotelId);
    }

    /** UC-24: closes a maintenance issue and returns the room to service as Dirty. */
    public void closeIssue(long managerId, long issueId) {
        MaintenanceIssue issue = rooms.findIssue(issueId);
        check(issue != null, "Unknown issue " + issueId);
        Room room = rooms.findById(issue.getRoomId());
        require(managerId, room.getHotelId());
        if (issue.getStatus() != IssueStatus.OPEN) throw new IllegalStateException("The issue is already closed");
        room.returnToService();
        if (!rooms.update(room, CleaningStatus.OUT_OF_SERVICE)) throw new IllegalStateException("The room was changed by someone else, please try again");
        issue.close();
        rooms.saveIssue(issue);
        audit.record(managerId, "Maintenance issue closed", "room:" + room.getId());
    }

    /** UC-25: adds, changes or deactivates an extra service. */
    public ExtraService saveService(long managerId, ExtraService service) {
        require(managerId, service.getHotelId());
        check(service.getName() != null && !service.getName().isBlank(), "Name is required");
        check(service.getPrice() != null && service.getPrice().signum() >= 0, "The price must be 0 or more");
        check(service.getId() == 0 || hotels.findServices(service.getHotelId()).stream().anyMatch(other -> other.getId() == service.getId()), "Unknown service " + service.getId());
        service.setName(service.getName().trim());
        ExtraService saved = hotels.saveService(service);
        audit.record(managerId, "Extra service saved: " + saved.getName(), "service:" + saved.getId());
        return saved;
    }

    /** UC-26: adds, changes or deactivates a promotion code. */
    public Promotion savePromotion(long managerId, Promotion promotion) {
        require(managerId, promotion.getHotelId());
        check(promotion.getCode() != null && promotion.getCode().matches("[A-Za-z0-9]{3,20}"), "The code needs 3 to 20 letters or digits");
        check(promotion.getDiscountPercent() >= 1 && promotion.getDiscountPercent() <= 100, "The discount must be 1 to 100 percent");
        check(promotion.getValidFrom() != null && promotion.getValidTo() != null, "Choose the first and the last day");
        check(!promotion.getValidTo().isBefore(promotion.getValidFrom()), "The last day must not be before the first day");
        List<Promotion> all = hotels.findPromotions(promotion.getHotelId());
        check(promotion.getId() == 0 || all.stream().anyMatch(other -> other.getId() == promotion.getId()), "Unknown promotion " + promotion.getId());
        check(all.stream().noneMatch(other -> other.getId() == promotion.getId() && !other.getCode().equals(promotion.getCode())), "The code of a promotion cannot be changed. Stop it and add a new one.");
        check(all.stream().noneMatch(other -> other.getId() != promotion.getId() && other.getCode().equalsIgnoreCase(promotion.getCode())), "The hotel already has this promotion code");
        Promotion saved = hotels.savePromotion(promotion);
        audit.record(managerId, "Promotion saved: " + saved.getCode(), "promotion:" + saved.getId());
        return saved;
    }

    /** UC-27: validates and saves the cancellation policy for new reservations. */
    public void setPolicy(long managerId, CancellationPolicy policy) {
        User manager = users.findById(managerId);
        long hotelId = manager instanceof HotelStaff ? ((HotelStaff) manager).getHotelId() : 0;
        require(managerId, hotelId);
        Hotel hotel = hotels.findById(hotelId);
        hotel.setPolicy(policy);                                             // the policy classes check the hours and the percentage
        hotels.save(hotel);
        audit.record(managerId, "Cancellation policy set to " + policy.type(), "hotel:" + hotelId);
    }

    /** UC-30: the visible reviews of the hotel. */
    public List<Review> findReviews(long hotelId) {
        access.requireStaff(hotelId, Permission.HOTEL_MANAGEMENT);
        return hotels.findReviews(hotelId).stream().filter(review -> !review.isHidden()).toList();
    }

    /** UC-30: saves the reply and notifies the guest. */
    public void replyToReview(long managerId, long reviewId, String text) {
        Review review = hotels.findReview(reviewId);
        check(review != null, "Unknown review " + reviewId);
        require(managerId, review.getHotelId());
        review.reply(text);
        hotels.saveReview(review);
        audit.record(managerId, "Review answered", "review:" + reviewId);
        notifier.sendMessage(review.getGuestId(), hotels.findById(review.getHotelId()).getName() + " answered your review: " + review.getManagerReply());
    }
}
