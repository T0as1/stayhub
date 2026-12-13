package stayhub.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * Life cycle of a reservation (Figure 8.2). The enumeration carries the rule that decides which
 * status changes are legal, so no other class has to repeat it.
 */
public enum ReservationStatus {
    PENDING, CONFIRMED, CHECKED_IN, COMPLETED, CANCELLED, EXPIRED, NO_SHOW;

    private Set<ReservationStatus> allowedNext() {
        switch (this) {
            case PENDING:    return EnumSet.of(CONFIRMED, EXPIRED, CANCELLED);
            case CONFIRMED:  return EnumSet.of(CONFIRMED, CHECKED_IN, CANCELLED, NO_SHOW);   // CONFIRMED -> CONFIRMED is a modification
            case CHECKED_IN: return EnumSet.of(COMPLETED);
            default:         return EnumSet.noneOf(ReservationStatus.class);                   // terminal states
        }
    }

    public boolean canTransitionTo(ReservationStatus next) { return allowedNext().contains(next); }

    /** An active reservation blocks its rooms for other guests. */
    public boolean blocksRooms() { return this == PENDING || this == CONFIRMED || this == CHECKED_IN; }

    public boolean isTerminal() { return allowedNext().isEmpty(); }
}
