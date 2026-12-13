package stayhub.model;

/** Thrown when a guest tries to pay after the hold of the reservation has run out. */
public class HoldExpiredException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public HoldExpiredException(String message) { super(message); }
}
