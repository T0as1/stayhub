package stayhub.model;

/** A physical room (Figure 10.3). */
public class Room {
    private final long id;
    private final long hotelId;
    private final long roomTypeId;
    private final String number;
    private final int floor;
    private CleaningStatus cleaningStatus;
    private boolean occupied;
    private boolean active;
    public Room(long id, long hotelId, long roomTypeId, String number, int floor, CleaningStatus cleaningStatus, boolean occupied, boolean active) {
        this.id = id;
        this.hotelId = hotelId;
        this.roomTypeId = roomTypeId;
        this.number = number;
        this.floor = floor;
        this.cleaningStatus = cleaningStatus;
        this.occupied = occupied;
        this.active = active;
    }

    public long getId() { return id; }
    public long getHotelId() { return hotelId; }
    public long getRoomTypeId() { return roomTypeId; }
    public String getNumber() { return number; }
    public int getFloor() { return floor; }
    public CleaningStatus getCleaningStatus() { return cleaningStatus; }
    public boolean isOccupied() { return occupied; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    /** A room can be assigned at check-in only when it is active, clean and empty. */
    public boolean isReadyForCheckIn() { return active && !occupied && cleaningStatus == CleaningStatus.CLEAN; }

    /** Figure 8.3: Available -> Occupied at check-in. */
    public void markOccupied() {
        if (!isReadyForCheckIn()) throw new IllegalStateException("Room " + number + " is not ready for check-in");
        this.occupied = true;
    }
    /** Occupied -> Dirty at check-out. */
    public void markDirty() { this.occupied = false; this.cleaningStatus = CleaningStatus.DIRTY; }
    /** Dirty -> Cleaning. */
    public void startCleaning() { require(!occupied && cleaningStatus == CleaningStatus.DIRTY, "start cleaning"); this.cleaningStatus = CleaningStatus.CLEANING; }
    /** Cleaning -> Available (clean and ready). */
    public void markClean() { require(!occupied && cleaningStatus == CleaningStatus.CLEANING, "be marked clean"); this.cleaningStatus = CleaningStatus.CLEAN; }
    /** Any vacant state -> OutOfService, when a maintenance issue is reported. */
    public void putOutOfService() { require(!occupied && cleaningStatus != CleaningStatus.OUT_OF_SERVICE, "be put out of service"); this.cleaningStatus = CleaningStatus.OUT_OF_SERVICE; }
    /** OutOfService -> Dirty, when the maintenance issue is closed. */
    public void returnToService() { require(cleaningStatus == CleaningStatus.OUT_OF_SERVICE, "return to service"); this.cleaningStatus = CleaningStatus.DIRTY; }

    private void require(boolean allowed, String what) {
        if (!allowed) throw new IllegalStateException("Room " + number + " (" + (occupied ? "OCCUPIED" : cleaningStatus) + ") cannot " + what);
    }
}
