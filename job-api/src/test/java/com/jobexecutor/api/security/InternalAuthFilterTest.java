package com.jobexecutor.api.security;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class InternalAuthFilterTest {

    @Mock FilterChain filterChain;

    @InjectMocks InternalAuthFilter filter;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(filter, "internalSecret", "internal-secret");
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsInternalAuth_whenCorrectSecretProvided() throws Exception {
        var request = new MockHttpServletRequest("POST", "/internal/jobs/some-id/running");
        request.addHeader("X-Internal-Secret", "internal-secret");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_INTERNAL"))).isTrue();
    }

    @Test
    void returns401_whenSecretIsMissing() throws Exception {
        var request = new MockHttpServletRequest("POST", "/internal/jobs/some-id/running");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void returns401_whenSecretIsWrong() throws Exception {
        var request = new MockHttpServletRequest("POST", "/internal/jobs/some-id/completed");
        request.addHeader("X-Internal-Secret", "wrong-secret");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void passesThrough_forNonInternalPaths() throws Exception {
        var request = new MockHttpServletRequest("POST", "/jobs");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void passesThrough_forAdminPaths_withoutInternalHeader() throws Exception {
        var request = new MockHttpServletRequest("GET", "/admin/tenants");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
