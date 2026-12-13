package stayhub.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import stayhub.model.*;
import stayhub.repository.ReservationRepository;
import stayhub.repository.RoomRepository;

/** Reports for one hotel and for the whole platform (UC-29 and UC-35). */
public class ReportService {
    private final AccessControl access;
    private final ReservationRepository reservations;
    private final RoomRepository rooms;
    private final InvoiceService invoices;
    private final PlatformSettings settings;

    public ReportService(AccessControl access, ReservationRepository reservations, RoomRepository rooms, InvoiceService invoices, PlatformSettings settings) {
        this.access = access; this.reservations = reservations; this.rooms = rooms; this.invoices = invoices; this.settings = settings;
    }

    /** UC-29: occupancy, revenue and reservation counts of one hotel. */
    public Report hotelReport(long hotelId, DateRange period) {
        access.requireManagerOrAdmin(hotelId);
        return report(hotelId, period);
    }

    /** UC-35: the same figures across all hotels, with the commission. */
    public Report platformReport(DateRange period) {
        access.require(Permission.PLATFORM_ADMINISTRATION);
        return report(0, period);
    }

    /** UC-29: how many of these reservations have each status. A status without reservations is left out. */
    public Map<ReservationStatus, Integer> countByStatus(long hotelId, DateRange period) {
        access.requireManagerOrAdmin(hotelId);
        Map<ReservationStatus, Integer> counts = new EnumMap<>(ReservationStatus.class);
        for (Reservation r : paidArrivals(hotelId, period)) counts.merge(r.getStatus(), 1, Integer::sum);
        return counts;
    }

    /** The reservations that were paid and start in the period. A hold that was never paid is no reservation for the reports. */
    private List<Reservation> paidArrivals(long hotelId, DateRange period) {
        return reservations.findByPeriod(hotelId, period).stream().filter(r -> !r.getCheckIn().isBefore(period.checkIn()) && reservations.findInvoice(r.getId()) != null).toList();
    }

    /**
     * The occupancy counts the booked nights of the period. The other figures belong to the paid reservations that start in the period:
     * the revenue is the approved charges minus the refunds, and the commission is a share of this revenue without its tax.
     */
    private Report report(long hotelId, DateRange period) {
        long nights = 0;
        for (Reservation r : reservations.findByPeriod(hotelId, period)) {
            ReservationStatus status = r.getStatus();
            if (status == ReservationStatus.CONFIRMED || status == ReservationStatus.CHECKED_IN || status == ReservationStatus.COMPLETED) nights += r.getRooms().size() * nightsWithin(r.getRange(), period);
        }
        BigDecimal revenue = BigDecimal.ZERO.setScale(2), withoutTax = revenue;
        List<Reservation> arrivals = paidArrivals(hotelId, period);
        for (Reservation r : arrivals) {
            Invoice invoice = reservations.findInvoice(r.getId());
            BigDecimal paid = invoices.amountPaid(r.getId()), net = invoice.sumOf(false), gross = net.add(invoice.getTaxAmount());
            revenue = revenue.add(paid);
            if (gross.signum() > 0) withoutTax = withoutTax.add(paid.multiply(net).divide(gross, 2, RoundingMode.HALF_UP));
        }
        int cancelled = (int) arrivals.stream().filter(r -> r.getStatus() == ReservationStatus.CANCELLED).count();
        long available = (long) rooms.countActive(hotelId) * period.nights();
        double occupancy = available == 0 ? 0 : Math.min(1, (double) nights / available);
        BigDecimal commission = withoutTax.multiply(settings.getCommissionRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return new Report(hotelId, period.checkIn(), period.checkOut().minusDays(1), occupancy, revenue, commission, arrivals.size(), cancelled);
    }

    private static long nightsWithin(DateRange stay, DateRange period) {
        LocalDate first = stay.checkIn().isAfter(period.checkIn()) ? stay.checkIn() : period.checkIn();
        LocalDate end = stay.checkOut().isBefore(period.checkOut()) ? stay.checkOut() : period.checkOut();
        return ChronoUnit.DAYS.between(first, end);
    }
}
