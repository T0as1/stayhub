package stayhub.model;

import java.math.BigDecimal;

/** Link between a reservation and a room, with the nightly rate used. */
public class ReservationRoom {
    private final long roomId;
    private final BigDecimal nightlyRate;
    public ReservationRoom(long roomId, BigDecimal nightlyRate) {
        this.roomId = roomId;
        this.nightlyRate = nightlyRate;
    }

    public long getRoomId() { return roomId; }
    public BigDecimal getNightlyRate() { return nightlyRate; }
    public BigDecimal subtotal(int nights) { return nightlyRate.multiply(BigDecimal.valueOf(nights)); }

}
