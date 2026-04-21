package com.jobexecutor.reconciler.partition;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Creates the next month's jobs partition 2 months in advance so there is always
 * a partition ready for incoming writes.
 */
@Component
public class PartitionManager {

    private static final Logger log = LoggerFactory.getLogger(PartitionManager.class);
    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy_MM");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final JdbcTemplate jdbc;

    public PartitionManager(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Scheduled(cron = "${reconciler.partition-cron:0 0 0 1 * *}")
    public void ensureNextPartitions() {
        LocalDate today = LocalDate.now();
        for (int monthsAhead = 1; monthsAhead <= 2; monthsAhead++) {
            LocalDate start = today.plusMonths(monthsAhead).withDayOfMonth(1);
            LocalDate end   = start.plusMonths(1);
            String name = "jobs_" + start.format(FMT);
            String sql = String.format(
                    "CREATE TABLE IF NOT EXISTS %s PARTITION OF jobs FOR VALUES FROM ('%s') TO ('%s')",
                    name, start.format(DATE), end.format(DATE));
            try {
                jdbc.execute(sql);
                log.info("Ensured partition: {}", name);
            } catch (Exception ex) {
                log.error("Failed to create partition {}", name, ex);
            }
        }
    }
}
