package com.likers.ams.security;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.AuthEventType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;

public class AbsoluteSessionExpirationFilter extends OncePerRequestFilter {
    public static final String SESSION_STARTED_AT_ATTRIBUTE = "AMS_SESSION_STARTED_AT";

    private final AmsSecurityProperties securityProperties;
    private final AuthEventService authEventService;
    private final Clock clock;

    public AbsoluteSessionExpirationFilter(
            AmsSecurityProperties securityProperties,
            AuthEventService authEventService,
            Clock clock
    ) {
        this.securityProperties = securityProperties;
        this.authEventService = authEventService;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (session == null
                || authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AccountPrincipal principal)) {
            filterChain.doFilter(request, response);
            return;
        }

        Object startedAtValue = session.getAttribute(SESSION_STARTED_AT_ATTRIBUTE);
        Instant expiresAt = startedAtValue instanceof Long startedAt
                ? Instant.ofEpochMilli(startedAt).plus(securityProperties.session().absoluteTimeout())
                : Instant.MIN;
        if (clock.instant().isBefore(expiresAt)) {
            filterChain.doFilter(request, response);
            return;
        }

        session.setAttribute(SessionLifecycleListener.END_REASON_ATTRIBUTE, true);
        try {
            authEventService.record(
                    principal.getEmployeeId(),
                    principal.getUsername(),
                    AuthEventType.SESSION_EXPIRED
            );
        } finally {
            session.invalidate();
            SecurityContextHolder.clearContext();
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json");
        response.getWriter().write("{\"code\":\"SESSION_EXPIRED\",\"message\":\"Session expired.\"}");
    }
}
