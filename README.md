# StayHub

A hotel reservation platform for many hotels, in the style of Booking.com, built as a Java desktop application. Guests search and book rooms, hotel staff run the front desk and the housekeeping, managers maintain their hotel, and the platform staff approve hotels, handle complaints and read the reports.

**Java 17 · JavaFX · SQLite (JDBC) · Maven · JUnit 5**

![Search page of StayHub](screenshots/figure-17-02-search-hotels.png)

- 39 use cases for 6 user roles, on 12 screens
- 98 classes and interfaces in four layers
- 142 automated tests, including a test of concurrent bookings
- 71 diagrams of the analysis and the design in [`docs/diagrams`](docs/diagrams)

## What it does

| Role | What the role can do |
|---|---|
| Guest | Register, log in and reset the password. Search hotels by city, dates and number of guests, filter by price, stars and amenities, and sort the results. See the room types, the free rooms and the reviews of a hotel. Book rooms with a 10-minute hold, a promotion code and special requests, and pay. Change or cancel a reservation, with a refund that follows the cancellation policy of the hotel. See the invoice, write a review and report a problem. |
| Receptionist | See the arrivals and departures of the day and find a reservation. Check a guest in to a clean room, add extra services to the bill, and check the guest out with the final bill. Book and check in a walk-in guest. |
| Housekeeping | See the rooms of the hotel by status, start and finish the cleaning of a room, and report a maintenance issue, which takes the room out of service. |
| Hotel manager | Maintain room types, rooms, seasonal rates, extra services and promotions. Choose the cancellation policy. Create staff accounts, close maintenance issues, reply to reviews, and read the hotel report with occupancy, revenue and commission. The report can be exported as a CSV file. |
| Support agent | Work on the complaints of guests, reply to them and issue manual refunds. A new complaint goes to the agent with the fewest open complaints. |
| Admin | Create hotels and approve, reject, suspend, reinstate or close them. Manage the user accounts, hide or show reviews, set the tax and commission rates, and read the platform report and the audit log. |

Three jobs run in the background. One releases the rooms of a hold that was not paid within 10 minutes. One marks a reservation as a no-show when the guest has not arrived by 23:00 on the check-in day. One sends a reminder on the day before the arrival.

## Screens

| | |
|---|---|
| ![Booking summary and payment](screenshots/figure-17-04-booking-and-payment.png)<br>Booking with the hold timer, the invoice and the payment | ![Front desk](screenshots/figure-17-06-front-desk.png)<br>Front desk: arrivals, departures and walk-ins |
| ![Housekeeping board](screenshots/figure-17-08-housekeeping-board.png)<br>Housekeeping board | ![Hotel reports and reviews](screenshots/figure-17-10-hotel-reports-and-reviews.png)<br>Hotel report and reviews |

The folder [`screenshots`](screenshots) has all twelve screens.

## Design

The code has four layers, and a package depends only on the packages below it.

| Layer | Packages | Content |
|---|---|---|
| Presentation | `stayhub.ui` | The application window and seven JavaFX screen classes. They hold no business rules. |
| Application | `stayhub.service`, `stayhub.job` | Eleven services with the steps of the use cases, the access control, and the scheduler with its three jobs. |
| Technical services | `stayhub.repository`, `stayhub.gateway` | The repositories, the audit log and the database class (the only place with SQL), and the payment gateway interface with its simulated implementation. |
| Domain | `stayhub.model`, `stayhub.util` | The entities, enumerations and data types with the business rules, money conversion and password hashing. |

`StayHubApp` in the package `stayhub` creates every object once and passes each object the objects that it uses.

Design decisions:

- **No overbooking.** `ReservationRepository.holdRooms` checks the availability and inserts the pending reservation in one write transaction (`BEGIN IMMEDIATE`). A test with several threads shows that two guests cannot book the same room.
- **State rules inside the domain classes.** `Reservation`, `Room`, `Hotel` and `Complaint` change their status only through their own operations, which refuse a change that the state diagram does not allow.
- **Strategy pattern for cancellation policies.** Flexible, Moderate, Strict and Non-refundable are classes that calculate the refund. A reservation keeps the policy under which it was booked.
- **One class for access control.** Every protected service operation first asks `AccessControl`, which reads the logged-in user again for each check. A screen that hides a button is therefore not the only protection.
- **Facade and repositories.** `BookingService` hides the order of the booking steps from the screens, and the repositories hide the database from the services.
- **Constructor injection.** The tests replace the clock and the payment gateway without any change to the services.
- **Security.** Passwords are stored as salted PBKDF2 hashes. Only the last four digits of a card are kept. Important changes are written to an audit log, and a session ends after 30 minutes without activity.
- **Money.** Amounts are `BigDecimal` values with two decimals and are stored as minor units.

| | |
|---|---|
| ![Layered architecture](docs/diagrams/11-architecture/Fig_11.01_Layered_architecture.png)<br>The four layers | ![State diagram of a reservation](docs/diagrams/08-state/Fig_08.02_Reservation.png)<br>Life cycle of a reservation |

The folder [`docs/diagrams`](docs/diagrams) contains all diagrams as pictures, and [`docs/diagrams/drawio`](docs/diagrams/drawio) their editable draw.io sources.

| Folder | Diagrams |
|---|---|
| `04-use-case` | 7 use-case diagrams with 39 use cases and 13 actors |
| `05-swimlane` | 25 swimlane diagrams that cover every use case |
| `06-sequence` | 18 sequence diagrams, among them the concurrent booking of the last room |
| `08-state` | 5 state diagrams: the user session, reservation, room, hotel and complaint |
| `09-client-object` | 2 client-object relation diagrams |
| `10-class` | The package diagram and 10 class diagrams, generated from the code |
| `11-architecture` | The layers and the deployment view |
| `12-component` | The component diagram with 14 components |

## Run it

Requirements:

- JDK 17 or later, 64-bit (the JavaFX libraries of the project exist only for 64-bit Java)
- Maven 3.8 or later

```
mvn test                                         # runs the 142 automated tests
mvn javafx:run                                   # opens the application window
mvn -q compile exec:java -Dexec.args="--demo"    # console walk-through: search, book, pay, cancel
```

The program creates its database in the file `stayhub.db` in the current folder. Delete the file to start again with the demonstration data: three hotels in Cairo, Giza and Hurghada.

If Maven reports that it cannot find `javafx-controls` with `win-x86` in its name, it is running on a 32-bit Java. Set `JAVA_HOME` to a 64-bit JDK 17 or later and check with `mvn -version`.

Demonstration accounts, all with the password `Password1`:

| Role | Email |
|---|---|
| Guest | `guest@stayhub.test` |
| Receptionist | `reception@stayhub.test` |
| Housekeeping | `housekeeping@stayhub.test` |
| Hotel manager | `manager@stayhub.test` |
| Support agent | `support@stayhub.test` |
| Admin | `admin@stayhub.test` |

The three hotel accounts belong to Nile View Hotel in Cairo.

Things to try:

- Pay with any card number of 12 to 19 digits. A number that ends in `0000` is declined, and the hold is released.
- Enter the promotion code `WELCOME10` at Nile View Hotel for 10 percent off. The code is valid until 31 December 2026.
- Book a room and do not pay. After 10 minutes the reservation is Expired and the room is free again.

## Tests

`mvn test` runs 142 tests in 21 test classes. They use a real SQLite file in a temporary folder.

| Group | Tests |
|---|---|
| Use-case flows through the services | 81 |
| Domain rules | 44 |
| Access control | 10 |
| Scheduled jobs | 3 |
| Concurrency | 2 |
| Screens | 2 |

## Simulated parts and limits

- The payment gateway is simulated. No real card is charged.
- Notifications are stored and printed in the console, and the password reset link is printed in the console.
- A room type cannot be deactivated, only its rooms.
- A hotel that the admin creates has no amenities.
- A stay that runs over the end of a season keeps the rate of its check-in day.
- A payment at check-out sends no notification.

## About

StayHub is the term project of the course CSE242/CSE232 Advanced Software Engineering at the Faculty of Engineering of Ain Shams University, Fall 2026. The project followed the phases of the course: requirements, use cases, analysis with noun extraction and CRC cards, design, and a prototype.

The figure numbers in the comments of the code and in the file names of `docs/diagrams` and `screenshots` are the figure numbers of the project report. [`CHANGES.md`](CHANGES.md) lists what was added to the design while the prototype was built.
