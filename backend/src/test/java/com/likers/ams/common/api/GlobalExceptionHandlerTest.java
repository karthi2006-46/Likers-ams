package com.likers.ams.common.api;

import com.likers.ams.attendance.AttendanceConflictException;
import com.likers.ams.report.ReportRangeException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        MDC.put("traceId", "test-trace-id");
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        mockMvc = MockMvcBuilders.standaloneSetup(new FailureController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .setValidator(validator)
                .build();
    }

    @AfterEach
    void tearDown() {
        MDC.remove("traceId");
    }

    @Test
    void domainConflictReturns409WithUnifiedEnvelope() throws Exception {
        mockMvc.perform(get("/test/conflict"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_CONFLICT"))
                .andExpect(jsonPath("$.message").value("Attendance already exists."))
                .andExpect(jsonPath("$.traceId").value("test-trace-id"))
                .andExpect(jsonPath("$.details").doesNotExist());
    }

    @Test
    void dataIntegrityViolationReturns409WithoutSqlDetails() throws Exception {
        mockMvc.perform(get("/test/data"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DATA_CONFLICT"))
                .andExpect(jsonPath("$.traceId").value("test-trace-id"));
    }

    @Test
    void accessDeniedReturns403() throws Exception {
        mockMvc.perform(get("/test/denied"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void responseStatusExceptionKeepsItsStatusAndReason() throws Exception {
        mockMvc.perform(get("/test/status"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("bad input"));
    }

    @Test
    void validationErrorsReturn400WithFieldDetails() throws Exception {
        mockMvc.perform(post("/test/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0]").value("name: must not be blank"));
    }

    @Test
    void reportRangeViolationReturns400WithAClearMessage() throws Exception {
        mockMvc.perform(get("/test/report-range"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_RANGE_INVALID"))
                .andExpect(jsonPath("$.message").value("The report range is limited to 92 days."));
    }

    @Test
    void unexpectedExceptionReturns500AndHidesInternals() throws Exception {
        mockMvc.perform(get("/test/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.traceId").value("test-trace-id"))
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret sql detail"))
                ));
    }

    @RestController
    static class FailureController {
        @GetMapping("/test/conflict")
        void conflict() {
            throw new AttendanceConflictException("Attendance already exists.");
        }

        @GetMapping("/test/data")
        void data() {
            throw new DataIntegrityViolationException("duplicate key");
        }

        @GetMapping("/test/denied")
        void denied() {
            throw new AccessDeniedException("nope");
        }

        @GetMapping("/test/status")
        void status() {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad input");
        }

        @GetMapping("/test/report-range")
        void reportRange() {
            throw new ReportRangeException("The report range is limited to 92 days.");
        }

        @PostMapping("/test/validate")
        void validate(@Valid @RequestBody Payload payload) {
        }

        @GetMapping("/test/boom")
        void boom() {
            throw new IllegalStateException("secret sql detail");
        }
    }

    record Payload(@NotBlank String name) {
    }
}
