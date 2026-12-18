package com.likers.ams.auth.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.PasswordChangeService;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SessionLifecycleListener;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private static final String PASSWORD_CHANGE_REQUIRED = "PASSWORD_CHANGE_REQUIRED";

    private final AuthenticationManager authenticationManager;
    private final SessionAuthenticationStrategy sessionAuthenticationStrategy;
    private final SecurityContextRepository securityContextRepository;
    private final PasswordChangeService passwordChangeService;
    private final Clock clock;

    public AuthController(
            AuthenticationManager authenticationManager,
            SessionAuthenticationStrategy sessionAuthenticationStrategy,
            SecurityContextRepository securityContextRepository,
            PasswordChangeService passwordChangeService,
            Clock clock
    ) {
        this.authenticationManager = authenticationManager;
        this.sessionAuthenticationStrategy = sessionAuthenticationStrategy;
        this.securityContextRepository = securityContextRepository;
        this.passwordChangeService = passwordChangeService;
        this.clock = clock;
    }

    @GetMapping("/csrf")
    public CsrfTokenResponse csrf(CsrfToken csrfToken) {
        return new CsrfTokenResponse(csrfToken.getToken());
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    org.springframework.security.authentication.UsernamePasswordAuthenticationToken
                            .unauthenticated(request.loginId(), request.password())
            );
        } catch (AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(new AuthError("INVALID_CREDENTIALS", "Invalid login ID or password."));
        }

        sessionAuthenticationStrategy.onAuthentication(authentication, servletRequest, servletResponse);
        servletRequest.getSession(true).setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                clock.millis()
        );
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, servletRequest, servletResponse);

        return ResponseEntity.ok(AuthenticatedUserResponse.from(authentication));
    }

    @GetMapping("/me")
    public AuthenticatedUserResponse me(Authentication authentication) {
        return AuthenticatedUserResponse.from(authentication);
    }

    @PostMapping("/password/change")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody PasswordChangeRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse
    ) {
        if (!(authentication.getPrincipal() instanceof AccountPrincipal principal)) {
            throw new BadCredentialsException("Authenticated account is invalid.");
        }
        passwordChangeService.changePassword(
                principal,
                request.currentPassword(),
                request.newPassword()
        );
        if (servletRequest.getSession(false) != null) {
            servletRequest.getSession(false).setAttribute(
                    SessionLifecycleListener.END_REASON_ATTRIBUTE,
                    true
            );
        }
        new SecurityContextLogoutHandler().logout(servletRequest, servletResponse, authentication);
        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(
            @NotBlank @Size(max = 100) String loginId,
            @NotBlank String password
    ) {
    }

    public record PasswordChangeRequest(
            @NotBlank String currentPassword,
            @NotBlank String newPassword
    ) {
    }

    public record CsrfTokenResponse(String token) {
    }

    public record AuthError(String code, String message) {
    }

    public record AuthenticatedUserResponse(
            String loginId,
            String role,
            boolean mustChangePassword
    ) {
        static AuthenticatedUserResponse from(Authentication authentication) {
            String role = authentication.getAuthorities().stream()
                    .map(authority -> authority.getAuthority())
                    .filter(authority -> authority.startsWith("ROLE_"))
                    .map(authority -> authority.substring("ROLE_".length()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Authenticated account has no assigned role."));
            boolean mustChangePassword = authentication.getAuthorities()
                    .contains(new SimpleGrantedAuthority(PASSWORD_CHANGE_REQUIRED));
            return new AuthenticatedUserResponse(authentication.getName(), role, mustChangePassword);
        }
    }
}
