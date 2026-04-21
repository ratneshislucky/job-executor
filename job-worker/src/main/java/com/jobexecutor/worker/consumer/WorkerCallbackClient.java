package com.jobexecutor.worker.consumer;

import com.jobexecutor.common.kafka.JobMessage;
import com.jobexecutor.worker.executor.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Calls the job-api internal endpoints to update job/run state after worker decisions.
 * Internal endpoints are secured by a shared secret header, not tenant API keys.
 */
@Component
public class WorkerCallbackClient {

    private static final Logger log = LoggerFactory.getLogger(WorkerCallbackClient.class);

    private final RestTemplate restTemplate;

    @Value("${worker.api-base-url:http://job-api:8080}")
    private String apiBaseUrl;

    @Value("${worker.internal-secret:changeme}")
    private String internalSecret;

    public WorkerCallbackClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }

    /** Returns false if the job is already in a terminal state (stale message — skip it). */
    public boolean markRunning(JobMessage message, String workerId) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Internal-Secret", internalSecret);
            restTemplate.postForEntity(
                    apiBaseUrl + "/internal/jobs/" + message.jobId() + "/running",
                    new HttpEntity<>(Map.of("workerId", workerId, "attemptNumber", message.attemptNumber()), headers),
                    Void.class);
            return true;
        } catch (HttpClientErrorException.Conflict ex) {
            log.info("Job {} is in a terminal state — discarding stale Kafka message", message.jobId());
            return false;
        } catch (Exception ex) {
            log.error("markRunning callback failed for jobId={}", message.jobId(), ex);
            return false;
        }
    }

    public void markCompleted(JobMessage message, JobResult result) {
        post("/internal/jobs/" + message.jobId() + "/completed",
                Map.of("result", result.data() != null ? result.data() : Map.of()));
    }

    public void scheduleRetry(JobMessage message, String errorMessage, long delayMs) {
        post("/internal/jobs/" + message.jobId() + "/retry",
                Map.of("errorMessage", errorMessage, "delayMs", delayMs,
                       "attemptNumber", message.attemptNumber()));
    }

    public void markDead(JobMessage message, String errorMessage) {
        post("/internal/jobs/" + message.jobId() + "/dead",
                Map.of("errorMessage", errorMessage));
    }

    private void post(String path, Object body) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Internal-Secret", internalSecret);
            restTemplate.postForEntity(apiBaseUrl + path, new HttpEntity<>(body, headers), Void.class);
        } catch (Exception ex) {
            log.error("Callback failed path={}", path, ex);
        }
    }
}
