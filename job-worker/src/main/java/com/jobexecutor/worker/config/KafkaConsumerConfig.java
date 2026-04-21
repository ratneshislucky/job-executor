package com.jobexecutor.worker.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;

@Configuration
@EnableKafka
public class KafkaConsumerConfig {
    // All Kafka consumer config is driven via application.yml.
    // Spring Boot auto-configures ConsumerFactory and kafkaListenerContainerFactory
    // using the spring.kafka.* properties defined there.
}
