package stayhub.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** A stay period. Check-out is exclusive: a stay ending on a day does not block a stay starting that day. */
public record DateRange(LocalDate checkIn, LocalDate checkOut) {
    public DateRange {
        if (checkIn == null || checkOut == null) throw new IllegalArgumentException("Dates are required");
        if (!checkOut.isAfter(checkIn)) throw new IllegalArgumentException("Check-out must be after check-in (CON-12)");
    }

    public int nights() { return (int) ChronoUnit.DAYS.between(checkIn, checkOut); }

    /** Two ranges overlap when each starts before the other ends. */
    public boolean overlaps(DateRange other) {
        return checkIn.isBefore(other.checkOut) && other.checkIn.isBefore(checkOut);
    }
}
