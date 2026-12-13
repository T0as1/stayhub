package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import stayhub.model.*;
import stayhub.model.RoomUnavailableException;

/** The key integrity test (CON-1, CON-2, CON-14): many guests request the last room at the same moment. */
class BookingConcurrencyTest {
    @TempDir Path dir;

    @Test void exactlyOneOfManyGuestsGetsTheLastRoom() throws Exception {
        TestApp t = new TestApp(dir);
        int guests = 8;
        LocalDate in = LocalDate.parse("2026-12-10");
        DateRange stay = new DateRange(in, in.plusDays(2));
        List<Guest> people = new ArrayList<>();
        for (int i = 0; i < guests; i++) people.add(t.newGuest("Racer Number" + (char) ('A' + i)));
        // Hotel 3, room type 7 (Suite) has exactly one room, B1 (id 14)
        ExecutorService pool = Executors.newFixedThreadPool(guests);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger won = new AtomicInteger(), refused = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        for (Guest g : people) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    t.app.bookingService.createReservation(g.getId(), new BookingRequest(g.getId(), 3, 7, 1, stay, 2, null, null));
                    won.incrementAndGet();
                } catch (RoomUnavailableException e) { refused.incrementAndGet(); }
                return null;
            }));
        }
        start.countDown();
        for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(1, won.get(), "exactly one booking must succeed");
        assertEquals(guests - 1, refused.get(), "all others must be refused");
        assertEquals(1, t.app.reservationRepo.findOverlapping(14, stay, java.time.LocalDateTime.now(t.clock)).size(), "the room has one active reservation");
    }

    @Test void aSecondGuestMayBookTheDayTheFirstOneLeaves() {
        TestApp t = new TestApp(dir);
        Guest a = t.newGuest("Back ToBack"), b = t.newGuest("Next Guest");
        LocalDate d = LocalDate.parse("2026-12-10");
        t.app.bookingService.createReservation(a.getId(), new BookingRequest(a.getId(), 3, 7, 1, new DateRange(d, d.plusDays(2)), 2, null, null));
        assertNotNull(t.app.bookingService.createReservation(b.getId(), new BookingRequest(b.getId(), 3, 7, 1, new DateRange(d.plusDays(2), d.plusDays(4)), 2, null, null)));
        assertThrows(RoomUnavailableException.class, () -> t.app.bookingService.createReservation(b.getId(), new BookingRequest(b.getId(), 3, 7, 1, new DateRange(d.plusDays(1), d.plusDays(3)), 2, null, null)));
    }
}
