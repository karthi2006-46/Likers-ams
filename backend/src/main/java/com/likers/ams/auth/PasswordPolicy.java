package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class PasswordPolicy {
    private static final int MAX_BCRYPT_PASSWORD_BYTES = 72;

    private final AmsSecurityProperties securityProperties;

    public PasswordPolicy(AmsSecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
    }

    public int minimumLength() {
        return securityProperties.password().minimumLength();
    }

    public int maxUtf8Bytes() {
        return MAX_BCRYPT_PASSWORD_BYTES;
    }

    /** Human-readable rules derived from the real configuration and policy, never hard-coded in templates. */
    public String rulesDescription() {
        return "At least " + minimumLength() + " characters and at most "
                + MAX_BCRYPT_PASSWORD_BYTES + " UTF-8 bytes.";
    }

    public void validate(String password) {
        if (password == null || password.length() < minimumLength()) {
            throw new PasswordPolicyViolationException(
                    "Password must be at least " + minimumLength() + " characters long."
            );
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes()) {
            throw new PasswordPolicyViolationException(
                    "Password must not exceed " + maxUtf8Bytes() + " UTF-8 bytes."
            );
        }
    }
}
