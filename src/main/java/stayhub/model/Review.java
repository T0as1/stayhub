package stayhub.model;

/** A guest's review of a completed stay. */
public class Review {
    private final long id;
    private final long reservationId;
    private final long hotelId;
    private final long guestId;
    private final int rating;
    private final String comment;
    private boolean hidden;
    private String managerReply;
    public Review(long id, long reservationId, long hotelId, long guestId, int rating, String comment, boolean hidden, String managerReply) {
        this.id = id;
        this.reservationId = reservationId;
        this.hotelId = hotelId;
        this.guestId = guestId;
        this.rating = rating;
        this.comment = comment;
        this.hidden = hidden;
        this.managerReply = managerReply;
    }

    public long getId() { return id; }
    public long getReservationId() { return reservationId; }
    public long getHotelId() { return hotelId; }
    public long getGuestId() { return guestId; }
    public int getRating() { return rating; }
    public String getComment() { return comment; }
    public boolean isHidden() { return hidden; }
    public String getManagerReply() { return managerReply; }

    /** UC-33: a hidden review is not shown and not counted in the average rating. */
    public void hide() { this.hidden = true; }
    public void show() { this.hidden = false; }
    /** UC-30: the reply of the hotel manager, 1 to 1,000 characters. A hidden review cannot be replied to. */
    public void reply(String text) {
        if (hidden) throw new IllegalStateException("A hidden review cannot be replied to");
        if (text == null || text.isBlank() || text.length() > 1000) throw new IllegalArgumentException("The reply needs 1 to 1,000 characters");
        this.managerReply = text.trim();
    }

}
