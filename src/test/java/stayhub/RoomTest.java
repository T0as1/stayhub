package stayhub;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import stayhub.model.CleaningStatus;
import stayhub.model.Room;

/** The room life cycle of Figure 8.3. */
class RoomTest {
    private Room clean() { return new Room(1, 1, 1, "101", 1, CleaningStatus.CLEAN, false, true); }

    @Test void aStayTakesTheRoomFromAvailableBackToAvailable() {
        Room r = clean();
        assertTrue(r.isReadyForCheckIn());
        r.markOccupied();
        assertFalse(r.isReadyForCheckIn());
        r.markDirty();
        assertEquals(CleaningStatus.DIRTY, r.getCleaningStatus());
        assertFalse(r.isOccupied());
        r.startCleaning();
        assertEquals(CleaningStatus.CLEANING, r.getCleaningStatus());
        r.markClean();
        assertTrue(r.isReadyForCheckIn());
    }

    @Test void onlyACleanEmptyRoomCanBeOccupied() {
        Room r = clean();
        r.markOccupied();
        assertThrows(IllegalStateException.class, r::markOccupied);            // already occupied
        r.markDirty();
        assertThrows(IllegalStateException.class, r::markOccupied);            // dirty
        assertThrows(IllegalStateException.class, r::markClean);               // cleaning has not started
    }

    @Test void maintenanceIsReportedOnlyOnAVacantRoomAndEndsAsDirty() {
        Room r = clean();
        r.markOccupied();
        assertThrows(IllegalStateException.class, r::putOutOfService);         // a guest is staying
        r.markDirty();
        r.putOutOfService();
        assertEquals(CleaningStatus.OUT_OF_SERVICE, r.getCleaningStatus());
        assertThrows(IllegalStateException.class, r::startCleaning);           // only closing the issue returns it
        r.returnToService();
        assertEquals(CleaningStatus.DIRTY, r.getCleaningStatus());
    }
}
