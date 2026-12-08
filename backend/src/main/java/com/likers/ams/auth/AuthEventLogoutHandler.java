package com.likers.ams.auth;

import com.likers.ams.security.SessionLifecycleListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

@Component
public class AuthEventLogoutHandler implements LogoutHandler {
    private final AuthEventService authEventService;

    public AuthEventLogoutHandler(AuthEventService authEventService) {
        this.authEventService = authEventService;
    }

    @Override
    public void logout(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication
    ) {
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            var session = request.getSession(false);
            if (session != null) {
                session.setAttribute(SessionLifecycleListener.END_REASON_ATTRIBUTE, true);
            }
            authEventService.record(
                    principal.getEmployeeId(),
                    principal.getUsername(),
                    AuthEventType.LOGOUT
            );
        }
    }
}
