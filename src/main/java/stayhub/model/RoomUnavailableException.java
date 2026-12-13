package stayhub.model;

/** Thrown when not enough rooms are free for a booking request. */
public class RoomUnavailableException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public RoomUnavailableException(String message) { super(message); }
}
