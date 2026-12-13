package stayhub.job;

import java.time.LocalDateTime;
import stayhub.model.Reservation;
import stayhub.model.ReservationStatus;
import stayhub.repository.AuditLog;
import stayhub.repository.ReservationRepository;
import stayhub.service.NotificationService;

/**
 * UC-15: after the cut-off hour of the check-in day, marks Confirmed reservations that were not checked in as
 * NoShow, writes the audit log and tells the guest about the penalty. A no-show is not refunded.
 */
public class NoShowJob implements ScheduledJob {
    private final ReservationRepository reservations;
    private final NotificationService notifier;
    private final AuditLog audit;
    private final int cutoffHour;

    public NoShowJob(ReservationRepository reservations, NotificationService notifier, AuditLog audit, int cutoffHour) {
        this.reservations = reservations; this.notifier = notifier; this.audit = audit; this.cutoffHour = cutoffHour;
    }

    @Override public void run(LocalDateTime now) {
        // Reservations of earlier days are always late. Those of today are late only after the cut-off hour.
        var day = now.getHour() >= cutoffHour ? now.toLocalDate() : now.toLocalDate().minusDays(1);
        for (Reservation r : reservations.findUnarrived(day)) {
            r.markNoShow();
            if (reservations.update(r, ReservationStatus.CONFIRMED)) {
                audit.record(0, "No-show marked", "reservation:" + r.getId());
                notifier.sendNoShowNotice(r);
            }
        }
    }

    @Override public String name() { return "NoShowJob"; }
}
