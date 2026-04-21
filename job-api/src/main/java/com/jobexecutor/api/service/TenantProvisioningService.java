package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.CreateTenantRequest;
import com.jobexecutor.api.dto.request.UpdateTenantRequest;
import com.jobexecutor.api.dto.response.TenantProvisionResponse;
import com.jobexecutor.api.kafka.TopicProvisioner;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.common.kafka.KafkaTopics;
import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class TenantProvisioningService {

    private static final Logger log = LoggerFactory.getLogger(TenantProvisioningService.class);

    private final TenantRepository tenantRepository;
    private final TopicProvisioner topicProvisioner;

    public TenantProvisioningService(TenantRepository tenantRepository,
                                     TopicProvisioner topicProvisioner) {
        this.tenantRepository = tenantRepository;
        this.topicProvisioner = topicProvisioner;
    }

    @Transactional
    public TenantProvisionResponse create(CreateTenantRequest request) {
        if (tenantRepository.findBySlug(request.slug()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Tenant with slug '" + request.slug() + "' already exists");
        }

        Tenant tenant = new Tenant();
        tenant.setName(request.name());
        tenant.setSlug(request.slug());
        tenant.setActive(true);
        tenant = tenantRepository.save(tenant);

        UUID tenantId = tenant.getId();

        TenantQuotaConfig quota = new TenantQuotaConfig();
        quota.setTenant(tenant);
        if (request.quota() != null) {
            var q = request.quota();
            if (q.rateLimitPerMin() != null)    quota.setRateLimitPerMin(q.rateLimitPerMin());
            if (q.maxConcurrentJobs() != null)  quota.setMaxConcurrentJobs(q.maxConcurrentJobs());
            if (q.idempotencyTtlHours() != null) quota.setIdempotencyTtlHours(q.idempotencyTtlHours());
        }
        quota.setKafkaJobTopic(KafkaTopics.jobTopic(tenantId.toString()));
        quota.setKafkaDlqTopic(KafkaTopics.dlqTopic(tenantId.toString()));
        tenant.setQuotaConfig(quota);

        TenantRetryConfig retry = new TenantRetryConfig();
        retry.setTenant(tenant);
        if (request.retry() != null) {
            var r = request.retry();
            if (r.maxAttempts() != null)    retry.setMaxAttempts(r.maxAttempts());
            if (r.baseDelayMs() != null)    retry.setBaseDelayMs(r.baseDelayMs());
            if (r.maxDelayMs() != null)     retry.setMaxDelayMs(r.maxDelayMs());
            if (r.backoffStrategy() != null) retry.setBackoffStrategy(r.backoffStrategy());
            if (r.jitterEnabled() != null)  retry.setJitterEnabled(r.jitterEnabled());
        }
        tenant.setRetryConfig(retry);

        tenant = tenantRepository.save(tenant);

        // Provision Kafka topics outside the TX so DB is committed first.
        // If topic creation fails, tenant is still created — operator can retry via PATCH.
        try {
            topicProvisioner.provisionForTenant(tenantId);
        } catch (Exception ex) {
            log.error("Kafka topic provisioning failed for tenantId={}. Tenant created but topics may be missing.",
                    tenantId, ex);
        }

        log.info("Tenant created: id={} slug={}", tenantId, tenant.getSlug());
        return TenantProvisionResponse.from(tenant);
    }

    @Transactional(readOnly = true)
    public List<TenantProvisionResponse> listAll() {
        return tenantRepository.findAllWithConfig().stream()
                .map(TenantProvisionResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public TenantProvisionResponse getById(UUID tenantId) {
        return tenantRepository.findActiveWithConfig(tenantId)
                .map(TenantProvisionResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Tenant not found: " + tenantId));
    }

    @Transactional
    public TenantProvisionResponse update(UUID tenantId, UpdateTenantRequest request) {
        Tenant tenant = tenantRepository.findActiveWithConfig(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Tenant not found: " + tenantId));

        if (request.name() != null) {
            tenant.setName(request.name());
        }

        if (request.quota() != null) {
            var q = request.quota();
            var quota = tenant.getQuotaConfig();
            if (q.rateLimitPerMin() != null)     quota.setRateLimitPerMin(q.rateLimitPerMin());
            if (q.maxConcurrentJobs() != null)   quota.setMaxConcurrentJobs(q.maxConcurrentJobs());
            if (q.idempotencyTtlHours() != null) quota.setIdempotencyTtlHours(q.idempotencyTtlHours());
        }

        if (request.retry() != null) {
            var r = request.retry();
            var retry = tenant.getRetryConfig();
            if (r.maxAttempts() != null)    retry.setMaxAttempts(r.maxAttempts());
            if (r.baseDelayMs() != null)    retry.setBaseDelayMs(r.baseDelayMs());
            if (r.maxDelayMs() != null)     retry.setMaxDelayMs(r.maxDelayMs());
            if (r.backoffStrategy() != null) retry.setBackoffStrategy(r.backoffStrategy());
            if (r.jitterEnabled() != null)  retry.setJitterEnabled(r.jitterEnabled());
        }

        tenant = tenantRepository.save(tenant);
        log.info("Tenant updated: id={}", tenantId);
        return TenantProvisionResponse.from(tenant);
    }

    @Transactional
    public void deactivate(UUID tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Tenant not found: " + tenantId));

        tenant.setActive(false);
        tenantRepository.save(tenant);

        // Best-effort topic cleanup — messages should be drained before calling this
        topicProvisioner.deprovisionForTenant(tenantId);
        log.info("Tenant deactivated: id={}", tenantId);
    }
}
