package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.Guest;
import stayhub.model.Notification;
import stayhub.model.NotificationType;

/** Notifications are stored for the user as well as sent through the (simulated) channel. */
class NotificationTest {
    @TempDir Path dir;

    @Test void aMessageIsStoredForItsUserAndSent() {
        TestApp t = new TestApp(dir);
        Guest guest = t.newGuest("Nour Hassan");
        t.app.notificationService.sendMessage(guest.getId(), "Your review received a reply.");
        List<Notification> stored = t.app.notificationService.findNotifications(guest.getId());
        assertEquals(1, stored.size());
        assertEquals(NotificationType.DECISION, stored.get(0).getType());
        assertEquals("Your review received a reply.", stored.get(0).getMessage());
        assertTrue(stored.get(0).isDelivered());
        assertEquals(1, t.app.notificationService.getOutbox().size());
    }

    @Test void theNewestNotificationComesFirst() {
        TestApp t = new TestApp(dir);
        Guest guest = t.newGuest("Nour Hassan");
        t.app.notificationService.sendMessage(guest.getId(), "first");
        t.app.notificationService.sendMessage(guest.getId(), "second");
        assertEquals("second", t.app.notificationService.findNotifications(guest.getId()).get(0).getMessage());
    }

    @Test void usersAreFoundByNameEmailOrRole() {
        TestApp t = new TestApp(dir);
        t.newGuest("Nour Hassan");
        assertEquals(1, t.app.accountService.findUsers("nour").size());
        assertEquals(1, t.app.accountService.findUsers("nour.hassan@test.com").size());
        assertTrue(t.app.accountService.findUsers("GUEST").stream().anyMatch(u -> u.getName().equals("Nour Hassan")));
    }
}
