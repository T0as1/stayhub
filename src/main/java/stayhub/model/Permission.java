package stayhub.model;

/**
 * What a role may do (role-based access, CR-2 and CON-4). Each permission stands for one group of use cases of
 * Section 4, so a screen or a service asks {@code user.may(Permission.FRONT_DESK)} before it works for the user.
 */
public enum Permission {
    BOOKING,                    // UC-07 to UC-13 and UC-37: a guest's own reservations, reviews and complaints
    FRONT_DESK,                 // UC-17 to UC-21
    HOUSEKEEPING,               // UC-22 and UC-23
    HOTEL_MANAGEMENT,           // UC-24 to UC-30
    COMPLAINT_HANDLING,         // UC-38 and UC-39
    PLATFORM_ADMINISTRATION     // UC-31 to UC-36
}
