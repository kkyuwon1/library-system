package library.db;

/** DB 작업이 실패했을 때. SQLException 을 감싸서 던진다. */
public class DataAccessException extends RuntimeException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
