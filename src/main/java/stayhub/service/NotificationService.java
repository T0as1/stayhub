package stayhub.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import stayhub.model.Notification;
import stayhub.model.NotificationType;
import stayhub.model.Reservation;
import stayhub.repository.UserRepository;

/**
 * Creates the notifications of the system, stores them for the user and sends them through the notification
 * channel. The channel is simulated: a message is printed and kept in an outbox that tests and the demo can read.
 * A real mail or SMS provider would replace the body of {@link #deliver}.
 */
public class NotificationService {
    private final UserRepository users;
    private final Clock clock;
    private final boolean print;
    private final List<String> outbox = new CopyOnWriteArrayList<>();

    public NotificationService(UserRepository users, Clock clock, boolean print) { this.users = users; this.clock = clock; this.print = print; }

    private void deliver(long userId, NotificationType type, String text) {
        users.saveNotification(new Notification(0, userId, type, text, LocalDateTime.now(clock), true));
        String line = "[" + type + " -> user " + userId + "] " + text;
        outbox.add(line);
        if (print) System.out.println(line);
    }

    public void sendConfirmation(Reservation reservation)       { deliver(reservation.getGuestId(), NotificationType.CONFIRMATION, "Reservation " + reservation.getId() + " is confirmed for " + reservation.getRange().checkIn() + " to " + reservation.getRange().checkOut() + "."); }
    public void sendCancellationNotice(Reservation reservation) { deliver(reservation.getGuestId(), NotificationType.CANCELLATION, "Reservation " + reservation.getId() + " is cancelled."); }
    public void sendModificationNotice(Reservation reservation) { deliver(reservation.getGuestId(), NotificationType.MODIFICATION, "Reservation " + reservation.getId() + " was changed to " + reservation.getRange().checkIn() + " to " + reservation.getRange().checkOut() + "."); }
    public void sendReminder(Reservation reservation)           { deliver(reservation.getGuestId(), NotificationType.REMINDER, "Your stay starts tomorrow (" + reservation.getRange().checkIn() + ")."); }
    public void sendNoShowNotice(Reservation reservation)       { deliver(reservation.getGuestId(), NotificationType.PENALTY, "Reservation " + reservation.getId() + " was marked as a no-show because nobody checked in. The amount paid is not refunded."); }
    /** A free-text message to one user: a password reset link, a decision about a hotel, or a reply to a review or a complaint. */
    public void sendMessage(long userId, String text) { deliver(userId, NotificationType.DECISION, text); }

    /** The stored notifications of a user, newest first. */
    public List<Notification> findNotifications(long userId) { return users.findNotifications(userId); }

    public List<String> getOutbox() { return outbox; }
}
