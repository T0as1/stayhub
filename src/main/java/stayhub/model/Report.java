package stayhub.model;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Result of a report (Figure 10.11). A hotelId of 0 means the whole platform. */
public record Report(long hotelId, LocalDate from, LocalDate to, double occupancyRate, BigDecimal revenue, BigDecimal commission, int reservationCount, int cancelledCount) {
    /** Cancelled reservations divided by all reservations of the period. */
    public double cancellationRate() { return reservationCount == 0 ? 0 : (double) cancelledCount / reservationCount; }

    /** Export report: the figures as CSV bytes. */
    public byte[] export(String format) {
        if (!"csv".equalsIgnoreCase(format)) throw new IllegalArgumentException("Only csv is supported");
        String csv = "hotelId,from,to,occupancyRate,revenue,commission,reservationCount,cancelledCount\n"
                + hotelId + "," + from + "," + to + "," + occupancyRate + "," + revenue + "," + commission + "," + reservationCount + "," + cancelledCount + "\n";
        return csv.getBytes(StandardCharsets.UTF_8);
    }
}
