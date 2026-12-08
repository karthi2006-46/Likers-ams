package com.likers.ams.auth;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AdminBootstrapProperties.class)
public class AdminBootstrapConfiguration {
    @Bean
    @ConditionalOnProperty(name = "ams.bootstrap.admin.enabled", havingValue = "true")
    ApplicationRunner bootstrapAdmin(
            AdminBootstrapService adminBootstrapService,
            AdminBootstrapProperties properties
    ) {
        return args -> adminBootstrapService.bootstrap(new AdminBootstrapService.BootstrapAdmin(
                properties.loginId(),
                properties.employeeCode(),
                properties.email(),
                properties.firstName(),
                properties.lastName(),
                properties.temporaryPassword()
        ));
    }
}
