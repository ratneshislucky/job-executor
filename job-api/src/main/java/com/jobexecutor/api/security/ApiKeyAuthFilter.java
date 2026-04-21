package com.jobexecutor.api.security;

import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final int PREFIX_LENGTH = 12;

    private final ApiKeyRepository apiKeyRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;

    public ApiKeyAuthFilter(ApiKeyRepository apiKeyRepository,
                            TenantRepository tenantRepository,
                            PasswordEncoder passwordEncoder) {
        this.apiKeyRepository = apiKeyRepository;
        this.tenantRepository = tenantRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (!StringUtils.hasText(header) || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        String rawKey = header.substring(BEARER_PREFIX.length()).trim();
        if (rawKey.length() < PREFIX_LENGTH) {
            filterChain.doFilter(request, response);
            return;
        }

        String prefix = rawKey.substring(0, PREFIX_LENGTH);

        apiKeyRepository.findByKeyPrefixAndIsActiveTrue(prefix)
                .filter(k -> passwordEncoder.matches(rawKey, k.getKeyHash()))
                .filter(k -> k.getExpiresAt() == null || k.getExpiresAt().isAfter(java.time.Instant.now()))
                .flatMap(k -> tenantRepository.findActiveWithConfig(k.getTenant().getId()))
                .ifPresent(tenant -> {
                    var principal = TenantPrincipal.from(tenant);
                    var auth = new UsernamePasswordAuthenticationToken(
                            principal, null, List.of(new SimpleGrantedAuthority("ROLE_TENANT")));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                });

        filterChain.doFilter(request, response);
    }
}
