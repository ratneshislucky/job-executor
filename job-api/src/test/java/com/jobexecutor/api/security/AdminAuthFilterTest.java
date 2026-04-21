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
class AdminAuthFilterTest {

    @Mock FilterChain filterChain;

    @InjectMocks AdminAuthFilter filter;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(filter, "adminSecret", "super-secret");
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsAdminAuth_whenCorrectSecretProvided() throws Exception {
        var request = new MockHttpServletRequest("POST", "/admin/tenants");
        request.addHeader("X-Admin-Secret", "super-secret");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"))).isTrue();
    }

    @Test
    void returns401_whenSecretIsMissing() throws Exception {
        var request = new MockHttpServletRequest("POST", "/admin/tenants");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void returns401_whenSecretIsWrong() throws Exception {
        var request = new MockHttpServletRequest("DELETE", "/admin/tenants/some-id");
        request.addHeader("X-Admin-Secret", "wrong-secret");
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        assertThat(response.getStatus()).isEqualTo(401);
        verify(filterChain, never()).doFilter(any(), any());
    }

    @Test
    void passesThrough_forNonAdminPaths() throws Exception {
        var request = new MockHttpServletRequest("POST", "/jobs");
        // No X-Admin-Secret header
        var response = new MockHttpServletResponse();

        filter.doFilterInternal(request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
