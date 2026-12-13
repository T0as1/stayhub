package stayhub;

import java.nio.file.Path;
import stayhub.model.Guest;
import stayhub.model.RegistrationForm;
import stayhub.repository.Database;

/** Builds a fresh application on a temporary database file with the demo hotels. */
final class TestApp {
    final StayHubApp app;
    final TestClock clock;

    TestApp(Path dir) {
        clock = TestClock.at("2026-11-24T10:00:00Z");
        Database db = Database.file(dir.resolve("test.db"));
        db.initialize(true);
        app = new StayHubApp(db, clock, false);
    }

    Guest newGuest(String name) {
        return app.accountService.register(new RegistrationForm(name, name.toLowerCase().replace(' ', '.') + "@test.com", "0100", "Password1"));
    }
}
