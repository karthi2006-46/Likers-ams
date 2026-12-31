package com.likers.ams.workreport.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.notification.EmailMessage;
import com.likers.ams.notification.EmailSender;
import com.likers.ams.notification.EmailTemplates;
import com.likers.ams.notification.NotificationChannel;
import com.likers.ams.notification.NotificationDeliveryRepository;
import com.likers.ams.notification.NotificationDeliveryStatus;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.task.TaskTimerRepository;
import com.likers.ams.workreport.EmployeeWorkReportEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = EmployeeWorkReportControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173",
                "ams.company-time-zone=Asia/Kolkata",
                "ams.company.name=Likers",
                "ams.notifications.email.enabled=true",
                "ams.notifications.email.from=noreply@example.test",
                "ams.notifications.email.daily-limit=90",
                "ams.notifications.email.frontend-base-url=https://ams.example.test",
                "ams.work-report.recipient=reports@example.test",
                "ams.work-report.max-age-days=7",
                "ams.work-report.double-send-guard-seconds=5"
        }
)
@AutoConfigureMockMvc
class EmployeeWorkReportControllerContractTest {
    private static final String BODY = """
            {"reportDate":"2026-12-29","clientToken":"token-1","summary":"Finished the release checklist",
             "tomorrowPlan":"Review sign-off","items":[
              {"title":"Checklist","minutes":30,"note":"Done","status":"COMPLETED"}]}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;
    @Autowired private TaskTimerRepository taskTimerRepository;
    @Autowired private NotificationDeliveryRepository deliveryRepository;
    @Autowired private com.likers.ams.workreport.WorkReportHistoryRepository historyRepository;
    @Autowired private EmailSender emailSender;
    @Autowired private com.likers.ams.workreport.WorkReportAttendanceReader attendanceReader;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.reset(employeeAccountRepository, taskTimerRepository,
                deliveryRepository, historyRepository, emailSender, attendanceReader);
        when(attendanceReader.read(eq(42L), any(), any()))
                .thenReturn(com.likers.ams.workreport.WorkReportAttendanceReader.AttendanceData.none());
        when(attendanceReader.sentTime(any())).thenReturn("29 Dec 2026, 09:30 Asia/Kolkata");
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(42L);
        employee.setEmployeeCode("EMP-42");
        employee.setEmail("employee@example.test");
        employee.setFirstName("Ada");
        employee.setLastName("Lovelace");
        when(employeeAccountRepository.findById(42L)).thenReturn(Optional.of(employee));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(historyRepository.countBySentAtUtcBetween(any(), any())).thenReturn(0L);
        org.mockito.Mockito.doAnswer(invocation -> invocation.getArgument(0))
                .when(historyRepository).save(any());
        when(taskTimerRepository.findDailyTimerRows(eq(42L), any(), any())).thenReturn(List.of());
    }

    @Test
    void employeeCanSendWorkReportWithHeaders() throws Exception {
        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.warning").doesNotExist());

        org.mockito.ArgumentCaptor<EmailMessage> captor = org.mockito.ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(captor.capture());
        assertThatEmail(captor.getValue());
    }

    @Test
    void adminCannotSendWorkReport() throws Exception {
        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden());
        verify(emailSender, never()).send(any());
    }

    @Test
    void anonymousCannotSendWorkReport() throws Exception {
        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isUnauthorized());
        verify(emailSender, never()).send(any());
    }

    @Test
    void sendRequiresCsrf() throws Exception {
        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden());
        verify(emailSender, never()).send(any());
    }

    @Test
    void rejectsInvalidDatesAndContent() throws Exception {
        assertBadRequest("""
                {"reportDate":"2026-12-30","clientToken":"t1","summary":"Future"}""");
        assertBadRequest("""
                {"reportDate":"2026-12-01","clientToken":"t2","summary":"Too old"}""");
        assertBadRequest("""
                {"reportDate":"2026-12-29","clientToken":"t3","summary":"   "}""");
        assertBadRequest(("""
                {"reportDate":"2026-12-29","clientToken":"t4","summary":"%s"}""").formatted("x".repeat(2001)));
        assertBadRequest("""
                {"reportDate":"2026-12-29","clientToken":"t5","summary":"Ok","items":[
                  {"title":"Checklist","minutes":10}]}""");
        assertBadRequest("""
                {"reportDate":"2026-12-29","summary":"Missing token"}""");
        verify(emailSender, never()).send(any());
    }

    @Test
    void quotaReachedReturns429InExistingErrorFormat() throws Exception {
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(90L);

        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyFor("token-quota-1", "2026-12-27")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Daily email limit reached. Please try again tomorrow."));
        verify(emailSender, never()).send(any());
    }

    @Test
    void providerFailureReturns502AndWritesNothing() throws Exception {
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyFor("token-provider-1", "2026-12-26")))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.message").value("Work report could not be sent. Please retry."));
        verify(employeeAccountRepository, never()).save(any());
        verify(deliveryRepository, never()).save(any());
        verify(taskTimerRepository, never()).save(any());
    }

    @Test
    void historyEndpointsAreEmployeeOnlyAndReturn404ForOtherEmployees() throws Exception {
        com.likers.ams.workreport.WorkReportHistory row = new com.likers.ams.workreport.WorkReportHistory();
        row.setId(7L);
        row.setEmployeeId(42L);
        row.setReportDate(java.time.LocalDate.of(2026, 12, 29));
        row.setSummary("Finished the release checklist");
        row.setTomorrowPlan("Review sign-off");
        row.setItemsJson(List.of(Map.of("title", "Checklist", "minutes", 30, "status", "COMPLETED",
                "note", "Done", "systemStatus", "DONE")));
        row.setAttendanceJson(Map.of("recorded", true, "loginTime", "9h 13m", "netWorkTime", "8h 13m"));
        row.setSentAtUtc(java.time.LocalDateTime.of(2026, 12, 29, 14, 0));
        row.setCreatedAtUtc(java.time.LocalDateTime.of(2026, 12, 29, 14, 0));
        when(historyRepository.findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                eq(42L), any(), any(), any()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(row)));
        when(historyRepository.findByIdAndEmployeeId(7L, 42L)).thenReturn(Optional.of(row));
        when(historyRepository.findByIdAndEmployeeId(7L, 99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/employee/work-reports/history")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(7))
                .andExpect(jsonPath("$.content[0].itemCount").value(1))
                .andExpect(jsonPath("$.content[0].completedCount").value(1));

        mockMvc.perform(get("/api/v1/employee/work-reports/history/7")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value("Finished the release checklist"))
                .andExpect(jsonPath("$.tomorrowPlan").value("Review sign-off"))
                .andExpect(jsonPath("$.items[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.attendance.netWorkTime").value("8h 13m"));

        mockMvc.perform(get("/api/v1/employee/work-reports/history/7")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(99L, "other", "Other", EmployeeRole.EMPLOYEE, false))))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/employee/work-reports/history")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/employee/work-reports/history/7"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void quotaIncludesStoredHistoryRows() throws Exception {
        when(historyRepository.countBySentAtUtcBetween(any(), any())).thenReturn(90L);

        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyFor("token-history-quota", "2026-12-24")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message").value("Daily email limit reached. Please try again tomorrow."));
        verify(emailSender, never()).send(any());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void failedHistorySaveStillReturnsSuccessWithWarning() throws Exception {
        org.mockito.Mockito.doThrow(new IllegalStateException("db down"))
                .when(historyRepository).save(any());

        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyFor("token-fail-save", "2026-12-25")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.warning").value(
                        com.likers.ams.workreport.EmployeeWorkReportEmailService.HISTORY_SAVE_WARNING));
        verify(emailSender).send(any());
    }

    @Test
    void trackedTasksEndpointIsEmployeeOnly() throws Exception {
        mockMvc.perform(get("/api/v1/employee/work-reports/tracked-tasks")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.today").value("2026-12-29"))
                .andExpect(jsonPath("$.reportDate").value("2026-12-29"));
        mockMvc.perform(get("/api/v1/employee/work-reports/tracked-tasks")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isForbidden());
    }

    private String bodyFor(String token, String date) {
        return BODY.replace("token-1", token).replace("2026-12-29", date);
    }

    private void assertBadRequest(String body) throws Exception {
        mockMvc.perform(post("/api/v1/employee/work-reports/send")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());
    }

    private void assertThatEmail(EmailMessage message) {
        org.assertj.core.api.Assertions.assertThat(message.to()).isEqualTo("reports@example.test");
        org.assertj.core.api.Assertions.assertThat(message.replyTo()).isEqualTo("employee@example.test");
        org.assertj.core.api.Assertions.assertThat(message.subject())
                .isEqualTo("[AMS-WORK-REPORT] EMP-42 2026-12-29");
        org.assertj.core.api.Assertions.assertThat(message.headers()).containsEntry("X-AMS-Report", "1");
        org.assertj.core.api.Assertions.assertThat(message.textBody())
                .contains("Finished the release checklist")
                .contains("BEGIN:AMS_WORK_REPORT");
    }

    private AccountPrincipal principal(EmployeeRole role) {
        return new AccountPrincipal(42L, "employee-1", "Ada Lovelace", role, false);
    }

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                System.currentTimeMillis()
        );
        return session;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @Import({
            SecurityConfiguration.class,
            GlobalExceptionHandler.class,
            EmployeeWorkReportController.class,
            EmployeeWorkReportEmailService.class,
            EmailTemplates.class,
            CompanyPeriodResolver.class,
            PasswordPolicy.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        @Primary Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-29T04:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        AuthenticationProvider authenticationProvider() {
            return org.mockito.Mockito.mock(AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        EmployeeAccountRepository employeeAccountRepository() {
            return org.mockito.Mockito.mock(EmployeeAccountRepository.class);
        }

        @Bean
        TaskTimerRepository taskTimerRepository() {
            return org.mockito.Mockito.mock(TaskTimerRepository.class);
        }

        @Bean
        NotificationDeliveryRepository notificationDeliveryRepository() {
            return org.mockito.Mockito.mock(NotificationDeliveryRepository.class);
        }

        @Bean
        EmailSender emailSender() {
            return org.mockito.Mockito.mock(EmailSender.class);
        }

        @Bean
        com.likers.ams.workreport.WorkReportAttendanceReader workReportAttendanceReader() {
            return org.mockito.Mockito.mock(com.likers.ams.workreport.WorkReportAttendanceReader.class);
        }

        @Bean
        com.likers.ams.workreport.WorkReportHistoryRepository workReportHistoryRepository() {
            return org.mockito.Mockito.mock(com.likers.ams.workreport.WorkReportHistoryRepository.class);
        }

        @Bean
        com.likers.ams.workreport.WorkReportHistoryService workReportHistoryService(
                com.likers.ams.workreport.WorkReportHistoryRepository historyRepository,
                com.likers.ams.report.CompanyPeriodResolver periodResolver
        ) {
            return new com.likers.ams.workreport.WorkReportHistoryService(historyRepository, periodResolver);
        }
    }
}
