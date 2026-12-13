package stayhub.repository;

/** Unchecked wrapper for a database error, so that services need no SQL knowledge. */
public class DataAccessException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public DataAccessException(String message, Throwable cause) { super(message, cause); }
}
