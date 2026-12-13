package stayhub.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import stayhub.model.Amenity;
import stayhub.model.DateRange;
import stayhub.model.Hotel;
import stayhub.model.RoomType;
import stayhub.model.SearchCriteria;
import stayhub.repository.HotelRepository;
import stayhub.model.Review;

/** Hotel search and hotel details (UC-05, UC-06). */
public class SearchService {
    private final HotelRepository hotels;
    private final Clock clock;

    public SearchService(HotelRepository hotels, Clock clock) { this.hotels = hotels; this.clock = clock; }

    public List<Hotel> searchHotels(SearchCriteria criteria) {
        if (criteria.range().checkIn().isBefore(LocalDateTime.now(clock).toLocalDate())) throw new IllegalArgumentException("The check-in date is in the past (CON-12)");
        return hotels.findAvailable(criteria, LocalDateTime.now(clock));
    }

    public Hotel getHotelDetails(long hotelId) {
        Hotel h = hotels.findById(hotelId);
        return h != null && h.isSearchable() ? h : null;
    }

    /** UC-06: the room types of a hotel with their capacity and base price. */
    public List<RoomType> findRoomTypes(long hotelId) { return hotels.findRoomTypes(hotelId); }

    /** UC-05 and UC-06: the room types with the price per night of a stay, cheapest first. The rate of the check-in day counts for the whole stay. */
    public List<RoomType> findRoomTypes(long hotelId, DateRange stay) { return hotels.findRoomTypes(hotelId, stay.checkIn()); }

    /** UC-06: the visible reviews of a hotel. */
    public List<Review> findReviews(long hotelId) { return hotels.findReviews(hotelId).stream().filter(review -> !review.isHidden()).toList(); }

    /** UC-05 and UC-06: the amenities of a hotel, or every amenity if the id is 0. */
    public List<Amenity> findAmenities(long hotelId) { return hotels.findAmenities(hotelId); }

    /** UC-06: the number of rooms of a type that are free for the stay at this moment. */
    public int countFreeRooms(RoomType type, DateRange range) { return hotels.countFreeRooms(type, range, LocalDateTime.now(clock)); }
}
