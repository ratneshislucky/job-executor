package com.jobexecutor.worker.dlq;

import com.jobexecutor.common.kafka.JobMessage;
import com.jobexecutor.common.kafka.KafkaTopics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class DlqProducer {

    private static final Logger log = LoggerFactory.getLogger(DlqProducer.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;

    public DlqProducer(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void send(JobMessage message, String errorMessage) {
        String tenantIdStr = message.tenantId().toString();
        String jobIdStr    = message.jobId().toString();
        String topic       = KafkaTopics.dlqTopic(tenantIdStr);

        var envelope = Map.of(
                "jobId",         jobIdStr,
                "tenantId",      tenantIdStr,
                "jobType",       message.jobType(),
                "payload",       message.payload(),
                "totalAttempts", message.attemptNumber(),
                "finalError",    errorMessage != null ? errorMessage : "unknown"
        );

        log.warn("Routing job to DLQ: jobId={} tenantId={} topic={} attempts={}",
                jobIdStr, tenantIdStr, topic, message.attemptNumber());

        kafkaTemplate.send(topic, jobIdStr, envelope)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish DLQ message jobId={} topic={}", jobIdStr, topic, ex);
                    } else {
                        log.info("DLQ message delivered: jobId={} topic={} partition={} offset={}",
                                jobIdStr, topic,
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
