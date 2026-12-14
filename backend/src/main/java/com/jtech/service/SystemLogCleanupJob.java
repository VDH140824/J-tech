package com.jtech.service;

import com.jtech.repository.SystemLogRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SystemLogCleanupJob {
    private static final Logger LOG=LoggerFactory.getLogger(SystemLogCleanupJob.class);
    private static final ZoneId ZONE=ZoneId.of("Asia/Ho_Chi_Minh");
    static final int BATCH_SIZE=500;
    // Bound work per run so a backlog cannot monopolize the shared scheduler.
    static final int MAX_BATCHES=20;
    private final SystemLogRepository repository;
    private final Clock clock;

    @Autowired
    public SystemLogCleanupJob(SystemLogRepository repository) {
        this(repository,Clock.system(ZONE));
    }

    SystemLogCleanupJob(SystemLogRepository repository, Clock clock) {
        this.repository=repository;
        this.clock=clock;
    }

    @Scheduled(cron="0 0 2 * * *",zone="Asia/Ho_Chi_Minh")
    public void cleanup() {
        LocalDateTime cutoff=LocalDateTime.now(clock.withZone(ZONE)).minusMonths(12);
        int technical=0;
        int expired=0;
        try {
            for (int batch=0;batch<MAX_BATCHES;batch++) {
                int removed=repository.deleteTechnicalBatch(BATCH_SIZE);
                technical+=removed;
                if (removed<BATCH_SIZE) break;
            }
            for (int batch=0;batch<MAX_BATCHES;batch++) {
                int removed=repository.deleteExpiredBatch(cutoff,BATCH_SIZE);
                expired+=removed;
                if (removed<BATCH_SIZE) break;
            }
            LOG.info("Audit cleanup completed: technical={}, expired={}, cutoff={}",technical,expired,cutoff);
        } catch (RuntimeException ex) {
            LOG.error("Audit cleanup interrupted: technical={}, expired={}; remaining rows will be retried next run",technical,expired,ex);
        }
    }
}
