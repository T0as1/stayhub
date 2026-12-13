package stayhub.repository;

import java.sql.SQLException;

/** A database action that may throw {@link SQLException}. */
@FunctionalInterface
public interface SqlFunction<T, R> {
    R apply(T t) throws SQLException;
}
