package stayhub.job;

import java.time.LocalDateTime;
import stayhub.model.Reservation;
import stayhub.repository.ReservationRepository;
import stayhub.service.NotificationService;

/** UC-16: reminds guests whose stay starts tomorrow. */
public class ReminderJob implements ScheduledJob {
    private final ReservationRepository reservations;
    private final NotificationService notifier;

    public ReminderJob(ReservationRepository reservations, NotificationService notifier) { this.reservations = reservations; this.notifier = notifier; }

    @Override public void run(LocalDateTime now) {
        for (Reservation r : reservations.findArriving(now.toLocalDate().plusDays(1))) notifier.sendReminder(r);
    }

    @Override public String name() { return "ReminderJob"; }
}
