package com.likers.ams.security;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "ams.security")
public record AmsSecurityProperties(
        @Valid @NotNull Session session,
        @Valid @NotNull Login login,
        @Valid @NotNull Password password,
        @Valid @NotNull SessionCookie sessionCookie
) {
    public record Session(
            @NotNull Duration absoluteTimeout
    ) {
    }

    public record Login(
            @Positive int maxFailedAttempts,
            @NotNull Duration lockoutDuration
    ) {
    }

    public record Password(
            @Positive int minimumLength
    ) {
    }

    public record SessionCookie(
            Boolean secure
    ) {
        public SessionCookie {
                secure = secure != null ? secure : Boolean.FALSE;
        }
    }
}
