package stayhub.job;

import java.time.LocalDateTime;
import stayhub.model.Reservation;
import stayhub.model.ReservationStatus;
import stayhub.repository.AuditLog;
import stayhub.repository.ReservationRepository;

/** UC-14: sets Pending reservations whose hold has run out to Expired, which frees their rooms. */
public class HoldExpiryJob implements ScheduledJob {
    private final ReservationRepository reservations;
    private final AuditLog audit;

    public HoldExpiryJob(ReservationRepository reservations, AuditLog audit) { this.reservations = reservations; this.audit = audit; }

    @Override public void run(LocalDateTime now) {
        for (Reservation r : reservations.findExpiredHolds(now)) {
            r.expire();
            if (reservations.update(r, ReservationStatus.PENDING)) audit.record(0, "Hold expired", "reservation:" + r.getId());
        }
    }

    @Override public String name() { return "HoldExpiryJob"; }
}
