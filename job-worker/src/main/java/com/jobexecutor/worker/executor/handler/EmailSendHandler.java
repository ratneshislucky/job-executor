package com.jobexecutor.worker.executor.handler;

import com.jobexecutor.worker.executor.JobContext;
import com.jobexecutor.worker.executor.JobHandler;
import com.jobexecutor.worker.executor.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Concrete handler for job type "email.send".
 *
 * Expected payload fields:
 *   - to      (required) — recipient email address
 *   - subject (required) — email subject line
 *   - body    (optional) — plain-text email body
 *
 * Replace the stub send() call with your real SMTP/SES/SendGrid integration.
 */
@Component
public class EmailSendHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(EmailSendHandler.class);

    @Override
    public String jobType() {
        return "email.send";
    }

    @Override
    public JobResult execute(JobContext context) {
        log.info("Executing email.send: jobId={} tenantId={} attempt={}/{}",
                context.jobId(), context.tenantId(),
                context.attemptNumber(), context.maxAttempts());

        String to      = (String) context.payload().get("to");
        String subject = (String) context.payload().get("subject");
        String body    = (String) context.payload().getOrDefault("body", "");

        if (to == null || to.isBlank()) {
            log.warn("email.send jobId={} missing 'to' field", context.jobId());
            return JobResult.failure("Missing required field: 'to'");
        }
        if (subject == null || subject.isBlank()) {
            log.warn("email.send jobId={} missing 'subject' field", context.jobId());
            return JobResult.failure("Missing required field: 'subject'");
        }

        try {
            String messageId = send(to, subject, body);
            log.info("Email sent successfully: jobId={} to={} messageId={}", context.jobId(), to, messageId);
            return JobResult.success(Map.of("messageId", messageId, "deliveredTo", to));
        } catch (Exception ex) {
            log.error("Email delivery failed: jobId={} to={} error={}", context.jobId(), to, ex.getMessage(), ex);
            return JobResult.failure("Email delivery failed: " + ex.getMessage());
        }
    }


    private String send(String to, String subject, String body) {
        // TODO: inject and call real MailClient here
        log.debug("STUB send → to={} subject='{}'", to, subject);
        return "mock-msg-id-" + System.currentTimeMillis();
    }
}
