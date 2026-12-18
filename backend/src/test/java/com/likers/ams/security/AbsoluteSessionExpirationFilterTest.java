package com.likers.ams.security;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.AuthEventType;
import com.likers.ams.auth.EmployeeRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AbsoluteSessionExpirationFilterTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private final AuthEventService authEventService = mock(AuthEventService.class);
    private final AccountPrincipal principal = new AccountPrincipal(
            42L,
            "employee-1",
            "Test Employee",
            EmployeeRole.EMPLOYEE,
            false
    );
    private final AbsoluteSessionExpirationFilter filter = new AbsoluteSessionExpirationFilter(
            new AmsSecurityProperties(
                    new AmsSecurityProperties.Session(Duration.ofMinutes(30)),
                    new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                        new AmsSecurityProperties.Password(12),
                        new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
            ),
            authEventService,
            Clock.fixed(NOW, ZoneOffset.UTC)
    );

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void expiredSessionIsInvalidatedAndAudited() throws Exception {
        MockHttpServletRequest request = authenticatedRequest();
        request.getSession().setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                NOW.minus(Duration.ofMinutes(30)).toEpochMilli()
        );
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] chainInvoked = {false};

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainInvoked[0] = true);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chainInvoked[0]).isFalse();
        assertThat(request.getSession(false)).isNull();
        verify(authEventService).record(42L, "employee-1", AuthEventType.SESSION_EXPIRED);
    }

    @Test
    void validSessionContinuesWithoutExpiryEvent() throws Exception {
        MockHttpServletRequest request = authenticatedRequest();
        request.getSession().setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                NOW.minus(Duration.ofMinutes(29)).toEpochMilli()
        );
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] chainInvoked = {false};

        filter.doFilter(request, response, (servletRequest, servletResponse) -> chainInvoked[0] = true);

        assertThat(chainInvoked[0]).isTrue();
        verify(authEventService, never()).record(42L, "employee-1", AuthEventType.SESSION_EXPIRED);
    }

    private MockHttpServletRequest authenticatedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        principal,
                        null,
                        principal.getAuthorities()
                )
        );
        return request;
    }
}
