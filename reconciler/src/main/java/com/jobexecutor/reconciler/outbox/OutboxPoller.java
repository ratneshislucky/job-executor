package com.jobexecutor.reconciler.outbox;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Reconciler-side outbox poller: a second, independent poller that picks up
 * any entries the job-api poller may have missed (e.g., during restarts).
 * Uses the same SKIP LOCKED pattern to avoid contention.
 */
@Component
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);
    private static final int BATCH = 50;

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public OutboxPoller(JdbcTemplate jdbc, KafkaTemplate<String, Object> kafkaTemplate,
                        ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelayString = "${reconciler.outbox-poll-ms:2000}")
    @Transactional
    public void poll() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, job_id, kafka_topic, kafka_key, payload::text AS payload
                FROM job_outbox
                WHERE published_at IS NULL AND fail_count < 5
                ORDER BY created_at
                LIMIT ?
                FOR UPDATE SKIP LOCKED
                """, BATCH);

        for (var row : rows) {
            long id = ((Number) row.get("id")).longValue();
            String topic = (String) row.get("kafka_topic");
            String key   = (String) row.get("kafka_key");

            Object payload;
            try {
                payload = objectMapper.readValue((String) row.get("payload"), Object.class);
            } catch (Exception ex) {
                log.error("Reconciler outbox payload parse failed id={}", id, ex);
                jdbc.update("UPDATE job_outbox SET fail_count = fail_count + 1, last_error = ? WHERE id = ?",
                        ex.getMessage(), id);
                continue;
            }

            try {
                kafkaTemplate.send(topic, key, payload).get();
                jdbc.update("UPDATE job_outbox SET published_at = ? WHERE id = ?",
                        Timestamp.from(Instant.now()), id);
            } catch (Exception ex) {
                log.error("Reconciler outbox publish failed id={}", id, ex);
                jdbc.update("UPDATE job_outbox SET fail_count = fail_count + 1, last_error = ? WHERE id = ?",
                        ex.getMessage(), id);
            }
        }
    }
}
