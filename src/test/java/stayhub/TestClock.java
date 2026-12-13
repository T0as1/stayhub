package stayhub;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock that tests can move forward, so hold expiry and cancellation windows can be tested without waiting. */
public class TestClock extends Clock {
    private volatile Instant now;

    public TestClock(Instant start) { this.now = start; }
    public static TestClock at(String isoInstant) { return new TestClock(Instant.parse(isoInstant)); }
    public void advance(Duration d) { now = now.plus(d); }

    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return this; }
    @Override public Instant instant() { return now; }
}
