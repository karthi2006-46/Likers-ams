package com.likers.ams.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ams.bootstrap.admin")
public record AdminBootstrapProperties(
        String loginId,
        String employeeCode,
        String email,
        String firstName,
        String lastName,
        String temporaryPassword
) {
}
