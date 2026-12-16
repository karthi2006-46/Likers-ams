package com.likers.ams.securitytests;

import com.likers.ams.auth.AuthEventService;
import com.likers.ams.securitytests.SecurityConfigurationTest.ProbeController;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = SecurityConfigurationTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class SecurityConfigurationTest {
    @Autowired
    private MockMvc mockMvc;

    @Test
    void unauthenticatedApiRequestsReturnUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/test/protected"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void authenticatedEmployeeCanAccessAuthenticatedApi() throws Exception {
        mockMvc.perform(get("/api/v1/test/protected"))
                .andExpect(status().isOk())
                .andExpect(content().string("ok"));
    }

    @Test
    @org.springframework.security.test.context.support.WithMockUser(
            authorities = {"ROLE_EMPLOYEE", "PASSWORD_CHANGE_REQUIRED"}
    )
    void temporaryPasswordAccountCannotAccessProtectedApiUntilPasswordChanges() throws Exception {
        mockMvc.perform(get("/api/v1/test/protected"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void employeeCannotAccessAdminOnlyApi() throws Exception {
        mockMvc.perform(get("/api/v1/test/admin"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanAccessAdminOnlyApi() throws Exception {
        mockMvc.perform(get("/api/v1/test/admin"))
                .andExpect(status().isOk())
                .andExpect(content().string("admin"));
    }

    @Test
    @WithMockUser(roles = "EMPLOYEE")
    void stateChangingRequestsRequireCsrfProtection() throws Exception {
        mockMvc.perform(post("/api/v1/test/mutation")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/test/mutation")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @ComponentScan(basePackages = "com.likers.ams.security")
    @Import({ProbeController.class, SecurityTestConfiguration.class})
    static class TestApplication {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SecurityTestConfiguration {
        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        @Primary
        AuthenticationProvider testAuthenticationProvider() {
            return new AuthenticationProvider() {
                @Override
                public Authentication authenticate(Authentication authentication) {
                    throw new BadCredentialsException("Authentication failed");
                }

                @Override
                public boolean supports(Class<?> authentication) {
                    return true;
                }
            };
        }
    }

    @RestController
    @RequestMapping("/api/v1/test")
    static class ProbeController {
        @GetMapping("/protected")
        String protectedResource() {
            return "ok";
        }

        @GetMapping("/admin")
        @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
        String adminResource() {
            return "admin";
        }

        @PostMapping("/mutation")
        String mutation() {
            return "changed";
        }
    }
}
