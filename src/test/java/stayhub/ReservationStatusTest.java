package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import stayhub.model.ReservationStatus;
import static stayhub.model.ReservationStatus.*;

/** The rules of Figure 8.2. */
class ReservationStatusTest {
    @Test void pendingCanBeConfirmedExpiredOrCancelled() {
        assertTrue(PENDING.canTransitionTo(CONFIRMED));
        assertTrue(PENDING.canTransitionTo(EXPIRED));
        assertTrue(PENDING.canTransitionTo(CANCELLED));
        assertFalse(PENDING.canTransitionTo(CHECKED_IN));
    }

    @Test void confirmedCanBeModifiedCancelledCheckedInOrNoShow() {
        assertTrue(CONFIRMED.canTransitionTo(CONFIRMED));
        assertTrue(CONFIRMED.canTransitionTo(CANCELLED));
        assertTrue(CONFIRMED.canTransitionTo(CHECKED_IN));
        assertTrue(CONFIRMED.canTransitionTo(NO_SHOW));
        assertFalse(CONFIRMED.canTransitionTo(COMPLETED));
    }

    @Test void checkedInCanOnlyBeCompleted() {
        assertTrue(CHECKED_IN.canTransitionTo(COMPLETED));
        assertFalse(CHECKED_IN.canTransitionTo(CANCELLED));
    }

    @Test void terminalStatesHaveNoExit() {
        for (ReservationStatus s : new ReservationStatus[] { EXPIRED, CANCELLED, NO_SHOW, COMPLETED }) {
            assertTrue(s.isTerminal());
            for (ReservationStatus next : ReservationStatus.values()) assertFalse(s.canTransitionTo(next));
        }
    }

    @Test void onlyActiveStatusesBlockRooms() {
        assertTrue(PENDING.blocksRooms()); assertTrue(CONFIRMED.blocksRooms()); assertTrue(CHECKED_IN.blocksRooms());
        assertFalse(EXPIRED.blocksRooms()); assertFalse(CANCELLED.blocksRooms()); assertFalse(NO_SHOW.blocksRooms()); assertFalse(COMPLETED.blocksRooms());
    }
}
