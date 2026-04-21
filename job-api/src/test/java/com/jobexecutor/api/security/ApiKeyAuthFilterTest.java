package com.jobexecutor.api.security;

import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import com.jobexecutor.common.model.ApiKey;
import com.jobexecutor.common.model.Tenant;
import com.jobexecutor.common.model.TenantQuotaConfig;
import com.jobexecutor.common.model.TenantRetryConfig;
import com.jobexecutor.common.model.enums.BackoffStrategy;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiKeyAuthFilterTest {

    @Mock ApiKeyRepository apiKeyRepository;
    @Mock TenantRepository tenantRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock FilterChain filterChain;

    @InjectMocks ApiKeyAuthFilter filter;

    private static final String RAW_KEY = "abcdefghijklMNOPQRSTUVWXYZ"; // > 12 chars
    private static final String PREFIX  = RAW_KEY.substring(0, 12);

    @BeforeEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsAuthentication_whenValidKeyProvided() throws Exception {
        ApiKey apiKey = activeKey();
        Tenant tenant = tenantWithConfig();

        when(apiKeyRepository.findByKeyPrefixAndIsActiveTrue(PREFIX)).thenReturn(Optional.of(apiKey));
        when(passwordEncoder.matches(RAW_KEY, apiKey.getKeyHash())).thenReturn(true);
        when(tenantRepository.findActiveWithConfig(apiKey.getTenant().getId())).thenReturn(Optional.of(tenant));

        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + RAW_KEY);
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
                .isInstanceOf(TenantPrincipal.class);
    }

    @Test
    void doesNotAuthenticate_whenKeyPrefixNotFound() throws Exception {
        when(apiKeyRepository.findByKeyPrefixAndIsActiveTrue(PREFIX)).thenReturn(Optional.empty());

        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + RAW_KEY);

        filter.doFilterInternal(request, new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(filterChain).doFilter(any(), any());
    }

    @Test
    void doesNotAuthenticate_whenHashMismatch() throws Exception {
        ApiKey apiKey = activeKey();
        when(apiKeyRepository.findByKeyPrefixAndIsActiveTrue(PREFIX)).thenReturn(Optional.of(apiKey));
        when(passwordEncoder.matches(RAW_KEY, apiKey.getKeyHash())).thenReturn(false);

        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + RAW_KEY);

        filter.doFilterInternal(request, new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void doesNotAuthenticate_whenKeyExpired() throws Exception {
        ApiKey apiKey = activeKey();
        apiKey.setExpiresAt(Instant.now().minusSeconds(3600));
        when(apiKeyRepository.findByKeyPrefixAndIsActiveTrue(PREFIX)).thenReturn(Optional.of(apiKey));
        when(passwordEncoder.matches(RAW_KEY, apiKey.getKeyHash())).thenReturn(true);

        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + RAW_KEY);

        filter.doFilterInternal(request, new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void skipsFilter_whenNoAuthorizationHeader() throws Exception {
        var request = new MockHttpServletRequest();
        filter.doFilterInternal(request, new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(apiKeyRepository, never()).findByKeyPrefixAndIsActiveTrue(any());
    }

    @Test
    void skipsFilter_whenTokenTooShort() throws Exception {
        var request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer short");

        filter.doFilterInternal(request, new MockHttpServletResponse(), filterChain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(apiKeyRepository, never()).findByKeyPrefixAndIsActiveTrue(any());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private ApiKey activeKey() {
        Tenant tenant = tenantWithConfig();
        ApiKey k = new ApiKey();
        k.setId(UUID.randomUUID());
        k.setKeyHash("$2a$12$hashedvalue");
        k.setKeyPrefix(PREFIX);
        k.setActive(true);
        k.setTenant(tenant);
        return k;
    }

    private Tenant tenantWithConfig() {
        var quota = new TenantQuotaConfig();
        quota.setRateLimitPerMin(100);
        quota.setMaxConcurrentJobs(10);
        quota.setIdempotencyTtlHours(24);
        quota.setKafkaJobTopic("jobs.test");
        quota.setKafkaDlqTopic("jobs.dlq.test");

        var retry = new TenantRetryConfig();
        retry.setMaxAttempts(5);
        retry.setBaseDelayMs(1000L);
        retry.setMaxDelayMs(300000L);
        retry.setBackoffStrategy(BackoffStrategy.EXPONENTIAL);
        retry.setJitterEnabled(true);

        Tenant t = new Tenant();
        t.setId(UUID.randomUUID());
        t.setSlug("acme");
        t.setActive(true);
        t.setQuotaConfig(quota);
        t.setRetryConfig(retry);
        return t;
    }
}
