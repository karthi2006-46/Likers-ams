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

    public void validate(String password) {
        if (password == null || password.length() < securityProperties.password().minimumLength()) {
            throw new PasswordPolicyViolationException(
                    "Password must be at least "
                            + securityProperties.password().minimumLength()
                            + " characters long."
            );
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BCRYPT_PASSWORD_BYTES) {
            throw new PasswordPolicyViolationException(
                    "Password must not exceed " + MAX_BCRYPT_PASSWORD_BYTES + " UTF-8 bytes."
            );
        }
    }
}
