package com.jobexecutor.reconciler.scheduler;

import com.fasterxml.jackson.core.type.TypeReference;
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
 * Promotes PENDING jobs whose scheduled_at <= now and next_attempt_at <= now
 * back into Kafka for pickup by workers.
 * Handles both first-time scheduling and retry re-queuing.
 */
@Component
public class ScheduledJobPromoter {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobPromoter.class);
    private static final int BATCH = 200;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public ScheduledJobPromoter(JdbcTemplate jdbc, KafkaTemplate<String, Object> kafkaTemplate,
                                ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
    }

    @Scheduled(fixedDelayString = "${reconciler.promoter-poll-ms:1000}")
    @Transactional
    public void promote() {
        Instant now = Instant.now();
        Timestamp nowTs = Timestamp.from(now);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT j.id, j.tenant_id, j.job_type, j.payload::text AS payload, j.priority,
                       j.attempts_made, j.max_attempts,
                       j.base_delay_ms, j.max_delay_ms, j.backoff_strategy, j.jitter_enabled,
                       j.scheduled_at, j.trace_context::text AS trace_context,
                       q.kafka_job_topic
                FROM jobs j
                JOIN tenant_quota_config q ON q.tenant_id = j.tenant_id
                WHERE j.status = 'PENDING'
                  AND (j.next_attempt_at IS NULL OR j.next_attempt_at <= ?)
                  AND j.scheduled_at <= ?
                ORDER BY j.priority DESC, j.scheduled_at
                LIMIT ?
                FOR UPDATE OF j SKIP LOCKED
                """, nowTs, nowTs, BATCH);

        for (var row : rows) {
            String jobId    = row.get("id").toString();
            String tenantId = row.get("tenant_id").toString();
            String topic    = (String) row.get("kafka_job_topic");

            Map<String, Object> payload;
            try {
                payload = objectMapper.readValue((String) row.get("payload"), MAP_TYPE);
            } catch (Exception ex) {
                log.error("Failed to parse payload for job={}", jobId, ex);
                continue;
            }

            var message = Map.ofEntries(
                    Map.entry("schemaVersion", (Object) 1),
                    Map.entry("jobId", jobId),
                    Map.entry("tenantId", tenantId),
                    Map.entry("jobType", row.get("job_type")),
                    Map.entry("payload", payload),
                    Map.entry("priority", row.get("priority")),
                    Map.entry("attemptNumber", ((Number) row.get("attempts_made")).intValue() + 1),
                    Map.entry("maxAttempts", row.get("max_attempts")),
                    Map.entry("baseDelayMs", row.get("base_delay_ms")),
                    Map.entry("maxDelayMs", row.get("max_delay_ms")),
                    Map.entry("backoffStrategy", row.get("backoff_strategy")),
                    Map.entry("jitterEnabled", row.get("jitter_enabled")),
                    Map.entry("scheduledAt", ((java.sql.Timestamp) row.get("scheduled_at")).toInstant().toString()),
                    Map.entry("producedAt", now.toString())
            );

            try {
                kafkaTemplate.send(topic, jobId, message).get();
                jdbc.update("UPDATE jobs SET status = 'RUNNING', updated_at = ? WHERE id = ?::uuid", nowTs, jobId);
                log.debug("Promoted job={} to topic={}", jobId, topic);
            } catch (Exception ex) {
                log.error("Failed to promote job={}", jobId, ex);
            }
        }
    }
}
