package com.jobexecutor.worker.consumer;

import com.jobexecutor.common.kafka.JobMessage;
import com.jobexecutor.worker.dlq.DlqProducer;
import com.jobexecutor.worker.executor.JobContext;
import com.jobexecutor.worker.executor.JobExecutorRegistry;
import com.jobexecutor.worker.executor.JobHandler;
import com.jobexecutor.worker.executor.JobResult;
import com.jobexecutor.worker.lease.LeaseManager;
import com.jobexecutor.worker.lease.LeaseRenewer;
import com.jobexecutor.worker.metrics.WorkerMetrics;
import com.jobexecutor.worker.retry.RetryPolicyEvaluator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class KafkaJobConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaJobConsumer.class);

    private final JobExecutorRegistry registry;
    private final LeaseManager leaseManager;
    private final RetryPolicyEvaluator retryEvaluator;
    private final DlqProducer dlqProducer;
    private final WorkerCallbackClient callbackClient;
    private final WorkerMetrics metrics;

    @Value("${worker.id:${random.uuid}}")
    private String workerId;

    public KafkaJobConsumer(JobExecutorRegistry registry,
                            LeaseManager leaseManager,
                            RetryPolicyEvaluator retryEvaluator,
                            DlqProducer dlqProducer,
                            WorkerCallbackClient callbackClient,
                            WorkerMetrics metrics) {
        this.registry       = registry;
        this.leaseManager   = leaseManager;
        this.retryEvaluator = retryEvaluator;
        this.dlqProducer    = dlqProducer;
        this.callbackClient = callbackClient;
        this.metrics        = metrics;
    }

    @KafkaListener(
            topicPattern      = "${worker.topic-pattern:jobs\\..*}",
            groupId           = "${spring.kafka.consumer.group-id:job-workers}",
            containerFactory  = "kafkaListenerContainerFactory",
            concurrency       = "${worker.consumer-concurrency:4}"
    )
    public void consume(ConsumerRecord<String, JobMessage> record, Acknowledgment ack) {
        JobMessage message = record.value();

        if (message == null) {
            log.warn("Null message at topic={} partition={} offset={} — deserialization failed, skipping",
                    record.topic(), record.partition(), record.offset());
            ack.acknowledge();
            return;
        }

        UUID jobId    = message.jobId();
        UUID tenantId = message.tenantId();

        log.info("Received job: jobId={} tenantId={} type={} attempt={}/{}",
                jobId, tenantId, message.jobType(), message.attemptNumber(), message.maxAttempts());

        if (!leaseManager.acquire(jobId, workerId)) {
            log.warn("Lease already held for jobId={} — duplicate delivery, skipping", jobId);
            metrics.recordLeaseSkipped();
            ack.acknowledge();
            return;
        }

        log.debug("Lease acquired: jobId={} workerId={}", jobId, workerId);
        if (!callbackClient.markRunning(message, workerId)) {
            metrics.recordTerminalStateSkipped();
            leaseManager.release(jobId, workerId);
            ack.acknowledge();
            return;
        }

        try {
            JobHandler handler = registry.find(message.jobType())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "No handler registered for job type: " + message.jobType()));

            var context = new JobContext(
                    jobId,
                    tenantId,
                    message.jobType(),
                    message.payload(),
                    message.attemptNumber(),
                    message.maxAttempts()
            );

            long startMs = System.currentTimeMillis();
            JobResult result;
            try (LeaseRenewer renewer = new LeaseRenewer(leaseManager, jobId, workerId)) {
                renewer.start();
                result = handler.execute(context);
                if (!renewer.isLeaseValid()) {
                    log.warn("Lease lost during execution — discarding result: jobId={}", jobId);
                    ack.acknowledge();
                    return;
                }
            }
            long durationMs = System.currentTimeMillis() - startMs;

            if (result.success()) {
                log.info("Job succeeded: jobId={} type={} durationMs={}", jobId, message.jobType(), durationMs);
                metrics.recordExecution(message.jobType(), "success", durationMs);
                callbackClient.markCompleted(message, result);
                leaseManager.release(jobId, workerId);
                ack.acknowledge();
            } else {
                log.warn("Job handler returned failure: jobId={} error={}", jobId, result.errorMessage());
                metrics.recordExecution(message.jobType(), "failure", durationMs);
                leaseManager.release(jobId, workerId);
                handleFailure(message, result.errorMessage(), ack);
            }

        } catch (IllegalArgumentException ex) {
            log.error("Unknown job type '{}' for jobId={} — routing to DLQ", message.jobType(), jobId, ex);
            metrics.recordExecution(message.jobType(), "unknown_type", 0);
            metrics.recordDlqSent(message.jobType());
            leaseManager.release(jobId, workerId);
            dlqProducer.send(message, ex.getMessage());
            callbackClient.markDead(message, ex.getMessage());
            ack.acknowledge();

        } catch (Exception ex) {
            log.error("Handler threw exception: jobId={} type={} attempt={} error={}",
                    jobId, message.jobType(), message.attemptNumber(), ex.getMessage(), ex);
            metrics.recordExecution(message.jobType(), "exception", 0);
            leaseManager.release(jobId, workerId);
            handleFailure(message, ex.getMessage(), ack);
        }
    }

    private void handleFailure(JobMessage message, String errorMessage, Acknowledgment ack) {
        UUID jobId = message.jobId();

        if (retryEvaluator.shouldRetry(message)) {
            long delayMs = retryEvaluator.nextDelayMs(message);
            log.info("Scheduling retry: jobId={} attempt={}/{} delayMs={}",
                    jobId, message.attemptNumber(), message.maxAttempts(), delayMs);
            callbackClient.scheduleRetry(message, errorMessage, delayMs);
        } else {
            log.warn("Job exhausted all retries: jobId={} attempts={} — moving to DLQ",
                    jobId, message.attemptNumber());
            metrics.recordDlqSent(message.jobType());
            dlqProducer.send(message, errorMessage);
            callbackClient.markDead(message, errorMessage);
        }

        ack.acknowledge();
    }
}
