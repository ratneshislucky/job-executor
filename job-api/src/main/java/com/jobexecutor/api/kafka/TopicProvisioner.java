package com.jobexecutor.api.kafka;

import com.jobexecutor.common.kafka.KafkaTopics;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class TopicProvisioner {

    private static final Logger log = LoggerFactory.getLogger(TopicProvisioner.class);

    private final KafkaAdmin kafkaAdmin;

    @Value("${kafka.topics.job-partitions:12}")
    private int jobPartitions;

    @Value("${kafka.topics.dlq-partitions:3}")
    private int dlqPartitions;

    @Value("${kafka.topics.replication-factor:1}")
    private short replicationFactor;

    public TopicProvisioner(KafkaAdmin kafkaAdmin) {
        this.kafkaAdmin = kafkaAdmin;
    }

    /**
     * Creates the per-tenant Kafka topics.
     * Safe to call if topics already exist — duplicates are silently ignored.
     */
    public void provisionForTenant(UUID tenantId) {
        String jobTopic = KafkaTopics.jobTopic(tenantId.toString());
        String dlqTopic = KafkaTopics.dlqTopic(tenantId.toString());

        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            Set<String> existing = admin.listTopics().names().get();

            List<NewTopic> toCreate = List.of(
                    jobTopic, dlqTopic
            ).stream()
                    .filter(name -> !existing.contains(name))
                    .map(name -> {
                        int partitions = name.startsWith("jobs.dlq") ? dlqPartitions : jobPartitions;
                        NewTopic topic = new NewTopic(name, partitions, replicationFactor);
                        if (!name.startsWith("jobs.dlq")) {
                            // 24-hour retention for job topics; Postgres is source of truth
                            topic.configs(Map.of(
                                    "retention.ms", String.valueOf(24 * 60 * 60 * 1000L),
                                    "cleanup.policy", "delete"
                            ));
                        } else {
                            // 7-day retention for DLQ topics for operator inspection
                            topic.configs(Map.of(
                                    "retention.ms", String.valueOf(7 * 24 * 60 * 60 * 1000L),
                                    "cleanup.policy", "delete"
                            ));
                        }
                        return topic;
                    })
                    .toList();

            if (!toCreate.isEmpty()) {
                admin.createTopics(toCreate).all().get();
                log.info("Provisioned Kafka topics for tenantId={}: {}", tenantId,
                        toCreate.stream().map(NewTopic::name).toList());
            } else {
                log.debug("Topics already exist for tenantId={}, skipping", tenantId);
            }
        } catch (Exception ex) {
            log.error("Failed to provision Kafka topics for tenantId={}", tenantId, ex);
            throw new RuntimeException("Kafka topic provisioning failed: " + ex.getMessage(), ex);
        }
    }

    /**
     * Deletes per-tenant topics. Used when deactivating a tenant.
     * Should be called only after confirming all messages are drained.
     */
    public void deprovisionForTenant(UUID tenantId) {
        String jobTopic = KafkaTopics.jobTopic(tenantId.toString());
        String dlqTopic = KafkaTopics.dlqTopic(tenantId.toString());

        try (AdminClient admin = AdminClient.create(kafkaAdmin.getConfigurationProperties())) {
            admin.deleteTopics(List.of(jobTopic, dlqTopic)).all().get();
            log.info("Deleted Kafka topics for tenantId={}", tenantId);
        } catch (Exception ex) {
            log.warn("Failed to delete Kafka topics for tenantId={}: {}", tenantId, ex.getMessage());
        }
    }
}
