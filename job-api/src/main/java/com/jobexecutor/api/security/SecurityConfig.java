package com.jobexecutor.api.security;

import com.jobexecutor.api.repository.ApiKeyRepository;
import com.jobexecutor.api.repository.TenantRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public ApiKeyAuthFilter apiKeyAuthFilter(ApiKeyRepository apiKeyRepository,
                                             TenantRepository tenantRepository,
                                             PasswordEncoder passwordEncoder) {
        return new ApiKeyAuthFilter(apiKeyRepository, tenantRepository, passwordEncoder);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   ApiKeyAuthFilter apiKeyAuthFilter,
                                                   AdminAuthFilter adminAuthFilter,
                                                   InternalAuthFilter internalAuthFilter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .securityContext(ctx -> ctx.securityContextRepository(new HttpSessionSecurityContextRepository()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/prometheus").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .requestMatchers("/internal/**").hasRole("INTERNAL")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> res.sendError(401, "Unauthorized"))
                )
                // AdminAuthFilter runs first: sets ROLE_ADMIN for /admin/** paths
                .addFilterBefore(adminAuthFilter, UsernamePasswordAuthenticationFilter.class)
                // InternalAuthFilter: sets ROLE_INTERNAL for /internal/** paths
                .addFilterAfter(internalAuthFilter, AdminAuthFilter.class)
                // ApiKeyAuthFilter runs last: sets ROLE_TENANT for tenant-facing paths
                .addFilterAfter(apiKeyAuthFilter, InternalAuthFilter.class)
                .build();
    }
}
