package com.likers.ams.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Production must never run on MySQL's root account or an empty password.
 * Fails fast at startup; the dev profile keeps its local-only defaults.
 */
@Component
@Profile("prod")
public class ProductionDatabaseGuard {

    public ProductionDatabaseGuard(
            @Value("${spring.datasource.username:}") String username,
            @Value("${spring.datasource.password:}") String password
    ) {
        if (username == null || username.isBlank() || "root".equalsIgnoreCase(username.trim())) {
            throw new IllegalStateException(
                    "Production requires a non-root DB_USERNAME for the application account."
            );
        }
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("Production requires DB_PASSWORD.");
        }
    }
}
