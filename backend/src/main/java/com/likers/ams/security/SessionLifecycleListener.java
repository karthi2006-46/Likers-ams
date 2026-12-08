package com.likers.ams.security;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.AuthEventType;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

public class SessionLifecycleListener implements HttpSessionListener {
    public static final String END_REASON_ATTRIBUTE = "AMS_SESSION_END_REASON";

    private final AuthEventService authEventService;

    public SessionLifecycleListener(AuthEventService authEventService) {
        this.authEventService = authEventService;
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) {
        var session = event.getSession();
        if (Boolean.TRUE.equals(session.getAttribute(END_REASON_ATTRIBUTE))) {
            return;
        }

        Object contextValue = session.getAttribute(
                HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY
        );
        if (contextValue instanceof SecurityContext securityContext) {
            Authentication authentication = securityContext.getAuthentication();
            if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
                authEventService.record(
                        principal.getEmployeeId(),
                        principal.getUsername(),
                        AuthEventType.SESSION_EXPIRED
                );
            }
        }
    }
}
