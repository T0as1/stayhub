package stayhub.model;

/** Input of a reservation modification (Figure 10.11). */
public record ChangeRequest(DateRange newRange, long newRoomTypeId) { }
