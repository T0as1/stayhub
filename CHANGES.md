# Changes to the design

No designed signature was changed. The additions below were made while the prototype was built. The report was updated after them, and the column Figure names the figure of the report that shows each addition.

| Where | Addition | Reason | Figure |
|---|---|---|---|
| `stayhub.ui` | Class `AppWindow` | The window, the header and the session (logged-in user, 30-minute limit) that all screens share. Screens receive it in the constructor after their services. | 10.6 |
| `AccountUI` | `showProfile()` | The page on which a logged-in user edits the profile (UC-04). | 10.6 |
| `AccountUI` | `changePassword(String currentPassword, String newPassword): void` | Calls the existing `AccountService.changePassword` (UC-04). | 10.6 |
| `stayhub.ui` | Package-private classes `Ui`, `Form`, `PaymentForm` | Page parts, text formats and forms that the screens share. | Not drawn (helpers of the screens) |
| `SearchUI` | `showSearchPage()` | Opens the search page from the header. | 10.6 |
| `SearchService` | `findAmenities(long hotelId): List<Amenity>` | Amenities for the filter and the hotel page; the id 0 returns all (UC-05, UC-06). | 10.7 |
| `SearchService` | `countFreeRooms(RoomType type, DateRange range): int` | Free rooms on the hotel page (UC-06). Information only, `holdRooms` decides. | 10.7 |
| `BookingService` | `previewInvoice(long reservationId): Invoice` | Total with tax and discount before the payment (UC-08). | 10.7 |
| `BookingService` | `findHotel(long hotelId): Hotel`, `findRoomTypes(long hotelId): List<RoomType>`, `findRoomType(Reservation reservation): RoomType` | Names on the reservation pages and the choice of a new room type (UC-07, UC-10). | 10.7 |
| `HotelRepository` | `findAmenities(long hotelId)`, `countFreeRooms(RoomType type, DateRange range, LocalDateTime now)`, `findRoomTypeOf(long roomId)` | Queries of the operations above. | 10.9 |
| `ReservationRepository` | `hasRoomsFor(Reservation reservation, ChangeRequest change, LocalDateTime now): boolean` | Refuses an impossible change before the card is charged (UC-10). `applyChange` still decides in its own transaction. | 10.9 |
| `FrontDeskUI` | `showFrontDesk()` | Opens the front desk page from the header. | 10.6 |
| `FrontDeskService` | `findReservations(long hotelId, LocalDate date)`, `findGuest(Reservation reservation): User`, `findAssignedRooms(Reservation reservation): List<Room>` | Search and details of the front desk page (UC-17, UC-18). | 10.8 |
| `FrontDeskService` | `findServices(long hotelId): List<ExtraService>`, `findRoomTypes(long hotelId): List<RoomType>`, `previewInvoice(long reservationId): Invoice` | Choices and summary for extra services and walk-ins (UC-20, UC-21). | 10.8 |
| `FrontDeskService` | Constructor gets a `HotelRepository` after the `UserRepository` | It needs the extra services and the room types. New association. | 10.8 |
| `ReservationRepository` | `updateWithRooms(Reservation reservation, ReservationStatus expected, List<Room> rooms): boolean` | Saves the reservation and its rooms in one transaction at check-in and check-out. | 10.9 |
| `ReservationRepository` | `replaceRoom(Reservation reservation, long oldRoomId, Room newRoom, LocalDateTime now): boolean` | Another room of the same type if the held one is not ready (UC-18). | 10.9 |
| `RoomRepository` | `findCleanRoom(long hotelId, long roomTypeId, DateRange stay, LocalDateTime now): Room` | Like `findCleanRoom(hotelId, roomTypeId)`, but skips rooms that another reservation needs. The check-in (UC-18) uses this one. | 10.9, 6.11 |
| `RoomRepository` | `update(Room room, CleaningStatus expected): boolean` | Saves the status of a vacant room only if nobody changed it first (UC-22, UC-23). | 10.9 |
| `HotelManagementService` | `findHotel(long hotelId): Hotel`, `findRoomTypes(long hotelId): List<RoomType>`, `findRooms(long hotelId): List<Room>`, `findSeasonalRates(long roomTypeId): Map<DateRange, BigDecimal>`, `findServices(long hotelId): List<ExtraService>`, `findPromotions(long hotelId): List<Promotion>` | The lists of the management pages (UC-24 to UC-27). | 10.8 |
| `HotelManagementService` | Constructor gets a `UserRepository` after the `RoomRepository` | Needed for the permission check of the manager. New association. | 10.8 |
| `ReportService` | Constructor gets an `InvoiceService` and the `PlatformSettings` after the `RoomRepository` | Amounts paid and the commission rate. New associations. | 10.7 |
| `SearchService` | `findRoomTypes(long hotelId, DateRange stay): List<RoomType>` | Prices of the stay, with the seasonal rate (UC-05, UC-06). | 10.7 |
| `HotelRepository` | `findRoomTypes(long hotelId, LocalDate on): List<RoomType>`, `findSeasonalRates(long roomTypeId): Map<DateRange, BigDecimal>`, `findPromotions(long hotelId): List<Promotion>` | Prices on a date, and the lists of UC-24 and UC-26. | 10.9 |
| `ReservationRepository` | `findByPeriod(long hotelId, DateRange period): List<Reservation>` | Data of the reports (UC-29, UC-35). | 10.9 |
| `RoomRepository` | `countActive(long hotelId): int`, `deactivate(long roomId): boolean` | Rooms for the occupancy (UC-29), and the check and the change of UC-24 in one transaction. | 10.9 |
| `ReportService` | `countByStatus(long hotelId, DateRange period): Map<ReservationStatus, Integer>` | Reservations by status (UC-29). | 10.7 |
| `AdminService` | `getSettings(): PlatformSettings` | Current rates (UC-34). | 10.8 |
| `AdminService` | Constructor gets a `RoomRepository` after the `HotelRepository` | A hotel is approved only with a room (UC-31). New association. | 10.8 |
| `ComplaintService` | `findReservation(Complaint complaint): Reservation`, `findGuest(Complaint complaint): User`, `findRefundable(long complaintId): BigDecimal` | Details of the complaint page (UC-38, UC-39). | 10.8 |
| `ComplaintService` | Constructor gets a `UserRepository` after the `ReservationRepository` and an `InvoiceService` after the `PaymentService` | Permission check, amount paid and the refund on the invoice. New associations. | 10.8, 6.16, 6.17 |
| `HotelRepository` | `update(Hotel hotel, HotelStatus expected): boolean` | Saves a hotel status only if nobody changed it first, and closes only without future reservations (UC-31). | 10.9 |
| `ReservationRepository` | `updateComplaint(Complaint complaint, ComplaintStatus expected): boolean`, `addRefundLine(long reservationId, String description, BigDecimal amount): void` | Status of a complaint (UC-38), and the refund on the invoice (UC-11, UC-39). | 10.9 |
| `AuditLog` | `find(String text, LocalDate from, LocalDate to): List<AuditLogEntry>` | Filter of UC-36. | 10.9 |
| `Invoice`, `InvoiceLine` | `sumOf(boolean refunds): BigDecimal`, `isRefund(): boolean` | A refund line lowers the total but not the tax. | 10.4 |
| `stayhub.service` | Class `AccessControl`: `enforce()`, `logIn(long userId)`, `logOut()` and the package-private checks | Knows the logged-in user and checks role, own reservation and own hotel (CR-2, CON-4, CON-5). | 10.7 |
| `AccountService`, `BookingService`, `FrontDeskService`, `HotelManagementService`, `ComplaintService`, `AdminService`, `ReportService` | Constructor gets the `AccessControl` as first argument | New association of each service. The signatures of the operations stay the same. | 10.7, 10.8 |
| `AppWindow` | Constructor `AppWindow(AccessControl access)` | The window tells it about login and logout. | 10.6 |
| `HotelRepository` | `findHotelIdOf(long roomTypeId): long` | The hotel of a room type for the permission check. | 10.9 |

Constructors of the screens, after their services: `SearchUI(SearchService, BookingUI, AppWindow)`, `BookingUI(BookingService, AppWindow)`, `ReservationUI(BookingService, ComplaintService, BookingUI, AppWindow)`, `FrontDeskUI(FrontDeskService, AppWindow)`, `ManagementUI(HotelManagementService, ReportService, AccountService, AppWindow)`, `AdminUI(AdminService, ComplaintService, ReportService, AccountService, AppWindow)`.

Behaviour of existing operations:

- `SearchService.searchHotels`: the price range and the amenities of `SearchCriteria` now filter the results. They were ignored before.
- `BookingService.quoteChange`: throws the reason if the change is not possible, so the guest sees it before paying.
- UC-10, price of a change: a room type that stays keeps the nightly rate of the booking, a new room type costs its current price, and the promotion still counts.
- UC-37: without an active support agent a complaint stays Submitted. A Resolved complaint counts as open until it is Closed.
- `InvoiceService.buildInvoice`: the lines read "Room 1 of 2" instead of the internal id of the room, because the hotel may assign another room at check-in.
- `InvoiceService.buildFinalBill`: the payments are negative lines of the returned bill and its total is the balance. The bill is not stored.
- UC-18: check-in is possible from the check-in day until the day before check-out. A reservation of several rooms gets all rooms, and `checkIn` returns the first.
- UC-21: a guest record without a password is stored with an empty password hash. The guest can set a password with the reset link.
- UC-24, seasonal rates: the rate of the check-in day counts for the whole stay, because a reservation stores one nightly rate for each room. The search, the booking, the walk-in and the change of a reservation use it. Seasons of a room type do not overlap, and the same days again get the new price.
- UC-10: the agreed rate stays only if the room type and the check-in day stay. Another check-in day gets the price of that day.
- UC-24: the type of an existing room cannot change. A room with a pending, confirmed or checked-in reservation cannot be deactivated. `RoomRepository.save` no longer writes the cleaning status of an existing room; only `update` does.
- UC-26: the discount is 1 to 100 percent, and a stay without a price is confirmed without the gateway. The code of a saved promotion cannot change.
- UC-28: a manager creates and deactivates only receptionists and housekeeping staff of the own hotel. Nobody deactivates the own account, and the last active admin stays active (UC-32).
- UC-29 and UC-35: the occupancy is the booked nights divided by the rooms in use times the days. The other figures count the paid reservations that check in during the period. The revenue is the approved charges minus the refunds, and the commission is a share of this revenue without its tax.
- UC-31: a hotel is created without a manager, and the page then asks for the first manager account. `HotelRepository.save` no longer writes the status of an existing hotel; only `update` does.
- UC-38: a complaint that found no active agent goes to the first agent who opens the complaints page.
- UC-39: an approved refund resolves the complaint, and the note is the reply to the guest. The refund is a line on the invoice, also on a finalized one, so it is not charged again at check-out, after a change or at a cancellation.
- `AccountService.completeReset`: a refused password no longer uses up the reset link.
- `AccountService.updateProfile`: an empty name is refused.
- Permissions (CR-2, CON-5): from the opening of the window, `AccessControl` checks the logged-in user in every service operation that reads or changes data of a guest, a hotel or the platform, also in the operations that receive only the id of a reservation. An operation with a user id works only for the user who is logged in. A refused operation throws `SecurityException`, and the screen shows its message. A deactivated account loses its access at once. Public are the search, registration, login and the password reset. `InvoiceService`, `PaymentService` and `NotificationService` are only called by other services and do not check again.
- `Payment.markApproved` keeps the time that `PaymentService` takes from the clock of the application.

## Differences from the report that are still open

- UC-24: a room type cannot be deactivated. The design has no operation for it.
- UC-31: a new hotel has no amenities, because the design has no operation to choose them. It is not found by an amenity filter.
- A stay over the end of a season has the rate of its check-in day for every night.
- UC-19: a payment at the check-out is confirmed by the receipt on the screen. No notification is sent for it.
