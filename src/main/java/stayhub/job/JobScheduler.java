package stayhub.job;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Runs the registered jobs at their intervals. The Scheduler actor of the diagrams is this class. */
public class JobScheduler {
    private final List<ScheduledJob> jobs = new ArrayList<>();
    private final List<Long> periods = new ArrayList<>();
    private final Clock clock;
    private ScheduledExecutorService executor;

    public JobScheduler(Clock clock) { this.clock = clock; }

    public void register(ScheduledJob job, long periodMinutes) { jobs.add(job); periods.add(periodMinutes); }

    public void start() {
        executor = Executors.newScheduledThreadPool(1, r -> { Thread t = new Thread(r, "stayhub-scheduler"); t.setDaemon(true); return t; });
        for (int i = 0; i < jobs.size(); i++) {
            ScheduledJob job = jobs.get(i);
            executor.scheduleAtFixedRate(() -> {
                try { job.run(LocalDateTime.now(clock)); }
                catch (RuntimeException e) { System.err.println("Job " + job.name() + " failed: " + e); }   // one failing run must not stop the schedule
            }, 0, periods.get(i), TimeUnit.MINUTES);
        }
    }

    public void stop() { if (executor != null) executor.shutdownNow(); }

    /** Runs every job once now. Used by tests and by the demo. */
    public void runAllOnce() { for (ScheduledJob j : jobs) j.run(LocalDateTime.now(clock)); }
}
