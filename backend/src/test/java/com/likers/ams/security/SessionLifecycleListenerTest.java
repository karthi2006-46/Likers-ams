package com.likers.ams.security;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.AuthEventType;
import com.likers.ams.auth.EmployeeRole;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import jakarta.servlet.http.HttpSessionEvent;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SessionLifecycleListenerTest {
    private final AuthEventService authEventService = mock(AuthEventService.class);
    private final SessionLifecycleListener listener = new SessionLifecycleListener(authEventService);
    private final AccountPrincipal principal = new AccountPrincipal(
            42L,
            "employee-1",
            "Test Employee",
            EmployeeRole.EMPLOYEE,
            false
    );

    @Test
    void recordsExpirationForDestroyedAuthenticatedSession() {
        MockHttpSession session = authenticatedSession();

        listener.sessionDestroyed(new HttpSessionEvent(session));

        verify(authEventService).record(42L, "employee-1", AuthEventType.SESSION_EXPIRED);
    }

    @Test
    void doesNotRecordSessionExpiryAfterExplicitLogout() {
        MockHttpSession session = authenticatedSession();
        session.setAttribute(SessionLifecycleListener.END_REASON_ATTRIBUTE, true);

        listener.sessionDestroyed(new HttpSessionEvent(session));

        verify(authEventService, never()).record(42L, "employee-1", AuthEventType.SESSION_EXPIRED);
    }

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal,
                null,
                principal.getAuthorities()
        ));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        return session;
    }
}
