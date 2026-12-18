package com.likers.ams.auth.api;

import com.likers.ams.auth.PasswordPolicyViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class AuthExceptionHandler {
    @ExceptionHandler(PasswordPolicyViolationException.class)
    public ResponseEntity<AuthController.AuthError> handlePasswordPolicyViolation(
            PasswordPolicyViolationException exception
    ) {
        return ResponseEntity.badRequest()
                .body(new AuthController.AuthError("PASSWORD_POLICY_VIOLATION", exception.getMessage()));
    }

    @ExceptionHandler({BadCredentialsException.class, UsernameNotFoundException.class})
    public ResponseEntity<AuthController.AuthError> handleAuthenticationFailure(
            RuntimeException exception
    ) {
        String message = exception instanceof BadCredentialsException
                ? exception.getMessage()
                : "Authenticated account no longer exists.";
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new AuthController.AuthError("AUTHENTICATION_FAILED", message));
    }
}
