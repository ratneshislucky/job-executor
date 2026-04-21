package com.jobexecutor.common.kafka;

public final class KafkaTopics {

    private KafkaTopics() {}

    public static final String SCHEDULED = "jobs.scheduled";

    public static String jobTopic(String tenantId) {
        return "jobs." + tenantId;
    }

    public static String dlqTopic(String tenantId) {
        return "jobs.dlq." + tenantId;
    }
}
