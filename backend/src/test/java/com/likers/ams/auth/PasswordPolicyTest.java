package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {
    @Test
    void rejectsPasswordsThatExceedBcryptUtf8ByteLimit() {
        PasswordPolicy policy = new PasswordPolicy(new AmsSecurityProperties(
                new AmsSecurityProperties.Session(Duration.ofHours(8)),
                new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                    new AmsSecurityProperties.Password(12),
                    new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
        ));

        assertThatThrownBy(() -> policy.validate("é".repeat(37)))
                .isInstanceOf(PasswordPolicyViolationException.class);
    }
}
