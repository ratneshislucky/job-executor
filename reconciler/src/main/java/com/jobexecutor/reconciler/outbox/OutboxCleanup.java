package com.jobexecutor.reconciler.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Component
public class OutboxCleanup {

    private static final Logger log = LoggerFactory.getLogger(OutboxCleanup.class);

    private final JdbcTemplate jdbc;

    public OutboxCleanup(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${reconciler.outbox-cleanup-cron:0 30 * * * *}")
    @Transactional
    public void deletePublished() {
        Instant cutoff = Instant.now().minusSeconds(3600);
        int deleted = jdbc.update(
                "DELETE FROM job_outbox WHERE published_at IS NOT NULL AND published_at < ?", cutoff);
        if (deleted > 0) log.info("Outbox cleanup: deleted {} published entries", deleted);
    }

    @Scheduled(cron = "${reconciler.dead-outbox-cleanup-cron:0 0 2 * * *}")
    @Transactional
    public void deleteDeadEntries() {
        int deleted = jdbc.update("DELETE FROM job_outbox WHERE fail_count >= 5");
        if (deleted > 0) log.warn("Outbox cleanup: deleted {} dead entries (fail_count >= 5)", deleted);
    }
}
