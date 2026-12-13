package stayhub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Text formats of dates in the database: ISO strings compare correctly as text. */
final class Sql {
    private Sql() { }
    static String ts(LocalDateTime t) { return t == null ? null : t.withNano(0).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME); }
    static LocalDateTime ts(String s) { return s == null ? null : LocalDateTime.parse(s); }
    static String d(LocalDate d) { return d.toString(); }
    static LocalDate d(String s) { return LocalDate.parse(s); }
}
