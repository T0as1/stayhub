package stayhub.job;

import java.time.LocalDateTime;

/** A task that the {@link JobScheduler} starts at fixed intervals (Figure 10.10). */
public interface ScheduledJob {
    void run(LocalDateTime now);
    String name();
}
