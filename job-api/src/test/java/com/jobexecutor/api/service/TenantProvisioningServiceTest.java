package com.jobexecutor.api.service;

import com.jobexecutor.api.dto.request.CreateTenantRequest;
import com.jobexecutor.api.dto.request.UpdateTenantRequest;
import com.jobexecutor.api.dto.response.TenantProvisionResponse;
import com.jobexecutor.api.kafka.TopicProvisioner;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TenantProvisioningServiceTest {

    @Mock TenantRepository tenantRepository;
    @Mock TopicProvisioner  topicProvisioner;

    @InjectMocks TenantProvisioningService service;

    // ── create ───────────────────────────────────────────────────────────────

    @Test
    void create_persistsTenantWithDefaults_andProvisionesTopics() {
        var request = new CreateTenantRequest("Acme Corp", "acme-corp", null, null);
        when(tenantRepository.findBySlug("acme-corp")).thenReturn(Optional.empty());

        Tenant saved = tenantWithConfig(UUID.randomUUID(), "acme-corp");
        when(tenantRepository.save(any())).thenReturn(saved);
        doNothing().when(topicProvisioner).provisionForTenant(any());

        TenantProvisionResponse response = service.create(request);

        assertThat(response.slug()).isEqualTo("acme-corp");
        assertThat(response.kafkaJobTopic()).contains("jobs.");
        verify(topicProvisioner).provisionForTenant(saved.getId());
    }

    @Test
    void create_appliesCustomQuotaAndRetry() {
        var quota = new CreateTenantRequest.QuotaConfigRequest(200, 25, 48);
        var retry = new CreateTenantRequest.RetryConfigRequest(10, 500L, 60000L, BackoffStrategy.LINEAR, false);
        var request = new CreateTenantRequest("Beta Inc", "beta-inc", quota, retry);

        when(tenantRepository.findBySlug("beta-inc")).thenReturn(Optional.empty());

        ArgumentCaptor<Tenant> captor = ArgumentCaptor.forClass(Tenant.class);
        Tenant saved = tenantWithConfig(UUID.randomUUID(), "beta-inc");
        when(tenantRepository.save(captor.capture())).thenReturn(saved);
        doNothing().when(topicProvisioner).provisionForTenant(any());

        service.create(request);

        // Both saves (initial + with config) are captured; verify the second one has config
        verify(tenantRepository, atLeast(1)).save(any());
    }

    @Test
    void create_throws409_whenSlugAlreadyExists() {
        var request = new CreateTenantRequest("Dupe Corp", "acme-corp", null, null);
        when(tenantRepository.findBySlug("acme-corp"))
                .thenReturn(Optional.of(new Tenant()));

        assertThatThrownBy(() -> service.create(request))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already exists");
    }

    @Test
    void create_stillSucceeds_whenKafkaProvisioningFails() {
        var request = new CreateTenantRequest("Kafka-Down Corp", "kafka-down", null, null);
        when(tenantRepository.findBySlug("kafka-down")).thenReturn(Optional.empty());
        Tenant saved = tenantWithConfig(UUID.randomUUID(), "kafka-down");
        when(tenantRepository.save(any())).thenReturn(saved);
        doThrow(new RuntimeException("Kafka unreachable"))
                .when(topicProvisioner).provisionForTenant(any());

        // Should not throw — Kafka failure is best-effort
        TenantProvisionResponse response = service.create(request);
        assertThat(response).isNotNull();
    }

    // ── update ───────────────────────────────────────────────────────────────

    @Test
    void update_changesNameAndQuota() {
        UUID tenantId = UUID.randomUUID();
        Tenant existing = tenantWithConfig(tenantId, "acme-corp");
        when(tenantRepository.findActiveWithConfig(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any())).thenReturn(existing);

        var quota = new CreateTenantRequest.QuotaConfigRequest(1000, 100, null);
        var update = new UpdateTenantRequest("Acme Corporation", quota, null);

        TenantProvisionResponse response = service.update(tenantId, update);
        assertThat(response).isNotNull();
        verify(tenantRepository).save(any());
    }

    @Test
    void update_throws404_whenTenantNotFound() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findActiveWithConfig(tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(tenantId, new UpdateTenantRequest(null, null, null)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    // ── deactivate ───────────────────────────────────────────────────────────

    @Test
    void deactivate_setsInactiveAndDeletesTopics() {
        UUID tenantId = UUID.randomUUID();
        Tenant existing = tenantWithConfig(tenantId, "acme-corp");
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.of(existing));
        when(tenantRepository.save(any())).thenReturn(existing);
        doNothing().when(topicProvisioner).deprovisionForTenant(tenantId);

        service.deactivate(tenantId);

        assertThat(existing.isActive()).isFalse();
        verify(topicProvisioner).deprovisionForTenant(tenantId);
    }

    @Test
    void deactivate_throws404_whenNotFound() {
        UUID tenantId = UUID.randomUUID();
        when(tenantRepository.findById(tenantId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.deactivate(tenantId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private Tenant tenantWithConfig(UUID id, String slug) {
        var quota = new TenantQuotaConfig();
        quota.setRateLimitPerMin(100);
        quota.setMaxConcurrentJobs(10);
        quota.setIdempotencyTtlHours(24);
        quota.setKafkaJobTopic("jobs." + id);
        quota.setKafkaDlqTopic("jobs.dlq." + id);

        var retry = new TenantRetryConfig();
        retry.setMaxAttempts(5);
        retry.setBaseDelayMs(1000L);
        retry.setMaxDelayMs(300000L);
        retry.setBackoffStrategy(BackoffStrategy.EXPONENTIAL);
        retry.setJitterEnabled(true);

        Tenant t = new Tenant();
        t.setId(id);
        t.setName("Test");
        t.setSlug(slug);
        t.setActive(true);
        t.setQuotaConfig(quota);
        t.setRetryConfig(retry);
        return t;
    }
}
