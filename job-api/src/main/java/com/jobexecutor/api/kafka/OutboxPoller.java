package com.jobexecutor.api.kafka;

import com.jobexecutor.api.repository.JobOutboxRepository;
import com.jobexecutor.common.model.JobOutbox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Component
public class OutboxPoller {

    private static final Logger log = LoggerFactory.getLogger(OutboxPoller.class);
    private static final int BATCH_SIZE = 100;
    private static final int MAX_FAIL_COUNT = 5;

    private final JobOutboxRepository outboxRepository;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    public OutboxPoller(JobOutboxRepository outboxRepository,
                        KafkaTemplate<String, Object> kafkaTemplate) {
        this.outboxRepository = outboxRepository;
        this.kafkaTemplate = kafkaTemplate;
    }

    @Scheduled(fixedDelayString = "${outbox.poll-interval-ms:500}")
    @Transactional
    public void poll() {
        List<JobOutbox> pending = outboxRepository.findPendingForUpdate(BATCH_SIZE);
        if (pending.isEmpty()) return;

        for (JobOutbox entry : pending) {
            try {
                kafkaTemplate.send(entry.getKafkaTopic(), entry.getKafkaKey(), entry.getPayload()).get();
                entry.setPublishedAt(Instant.now());
            } catch (Exception ex) {
                log.error("Outbox publish error for jobId={}", entry.getJobId(), ex);
                entry.setFailCount(entry.getFailCount() + 1);
                entry.setLastError(ex.getMessage());
            }
        }
        outboxRepository.saveAll(pending);
    }

    @Scheduled(cron = "${outbox.cleanup-cron:0 0 * * * *}")
    @Transactional
    public void cleanup() {
        Instant cutoff = Instant.now().minusSeconds(3600);
        outboxRepository.deletePublishedBefore(cutoff);
        outboxRepository.deleteDeadEntries(MAX_FAIL_COUNT);
    }
}
