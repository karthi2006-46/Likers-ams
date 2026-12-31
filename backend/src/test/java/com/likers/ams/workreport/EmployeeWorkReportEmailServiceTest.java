package com.likers.ams.workreport;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.notification.EmailMessage;
import com.likers.ams.notification.EmailSender;
import com.likers.ams.notification.EmailTemplates;
import com.likers.ams.notification.NotificationChannel;
import com.likers.ams.notification.NotificationDeliveryRepository;
import com.likers.ams.notification.NotificationDeliveryStatus;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.security.AmsSecurityProperties;
import com.likers.ams.task.TaskAssignmentStatus;
import com.likers.ams.task.TaskPriority;
import com.likers.ams.task.TaskTimerRepository;
import com.likers.ams.workreport.api.EmployeeWorkReportSendRequest;
import com.likers.ams.workreport.api.TrackedTasksResponse;
import com.likers.ams.workreport.api.WorkReportSendResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Mock-only tests for the email-only work report (no SMTP, no database). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EmployeeWorkReportEmailServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T04:00:00Z"); // 09:30 IST
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 29);
    private static final Long EMPLOYEE_ID = 42L;
    private static final String TOKEN = "client-token-1";
    private static final String SECRET_SUMMARY = "CONFIDENTIAL-SUMMARY-DO-NOT-LOG";

    @Mock private EmailSender emailSender;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private TaskTimerRepository taskTimerRepository;
    @Mock private NotificationDeliveryRepository deliveryRepository;
    @Mock private WorkReportHistoryRepository historyRepository;
    @Mock private WorkReportAttendanceReader attendanceReader;

    private EmployeeWorkReportEmailService service;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        service = new ServiceBuilder().build();
        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(logAppender);
    }

    @Test
    void sendsV2EmailThenSavesHistoryOnlyAfterProviderAcceptance() {
        stubSuccessfulSend();

        WorkReportSendResponse response = service.send(EMPLOYEE_ID, validRequest());

        assertThat(response.status()).isEqualTo("SENT");
        assertThat(response.warning()).isNull();
        ArgumentCaptor<EmailMessage> messageCaptor = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(messageCaptor.capture());
        EmailMessage message = messageCaptor.getValue();
        assertThat(message.to()).isEqualTo("reports@example.test");
        assertThat(message.replyTo()).isEqualTo("employee@example.test");
        assertThat(message.subject()).isEqualTo("[AMS-WORK-REPORT] EMP-42 2026-12-29");
        assertThat(message.headers()).containsEntry("X-AMS-Report", "1");
        assertThat(message.textBody())
                .contains("Daily Work Report", "Sent:", "Likers")
                .contains("EMPLOYEE", "Ada <script> Lovelace", "EMP-42", "Engineering", "Developer")
                .contains("ATTENDANCE", "General Shift (09:00 - 18:00)", "09:02", "18:15",
                        "9h 13m", "1h 00m", "8h 13m", "0h 02m", "0h 13m")
                .contains("WORK SUMMARY", "Fix <login> & bug", "Core", "HIGH", "Total tracked time 0h 45m")
                .contains("SUMMARY", SECRET_SUMMARY)
                .contains("TOMORROW'S PLAN / FOLLOW-UP", "Plan & <review> tomorrow")
                .contains("BEGIN:AMS_WORK_REPORT", "AMS-REPORT-FORMAT: 2",
                        "ITEM:Fix <login> & bug|Core|HIGH|0h 45m|COMPLETED|IN_PROGRESS|note with \"quotes\" and <tags>",
                        "TOMORROW_PLAN:Plan & <review> tomorrow", "END:AMS_WORK_REPORT");
        assertThat(message.htmlBody())
                .contains("Ada &lt;script&gt; Lovelace", "Fix &lt;login&gt; &amp; bug",
                        "note with &quot;quotes&quot; and &lt;tags&gt;",
                        "Plan &amp; &lt;review&gt; tomorrow", "Completed", "System: IN_PROGRESS",
                        "9h 13m", "0h 45m")
                .doesNotContain("<script>");
        assertThat(message.toString()).doesNotContain(SECRET_SUMMARY);

        ArgumentCaptor<WorkReportHistory> historyCaptor = ArgumentCaptor.forClass(WorkReportHistory.class);
        verify(historyRepository).save(historyCaptor.capture());
        WorkReportHistory saved = historyCaptor.getValue();
        assertThat(saved.getEmployeeId()).isEqualTo(EMPLOYEE_ID);
        assertThat(saved.getReportDate()).isEqualTo(TODAY);
        assertThat(saved.getSummary()).isEqualTo(validRequest().summary());
        assertThat(saved.getItemsJson()).hasSize(1);
        assertThat(saved.getItemsJson().getFirst()).containsEntry("status", "COMPLETED");
        assertThat(saved.getTomorrowPlan()).isEqualTo("Plan & <review> tomorrow");
        assertThat(saved.getAttendanceJson()).containsEntry("netWorkTime", "8h 13m");
        assertThat(saved.getSentAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        assertThat(String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList()))
                .contains("employeeId=42 reportDate=2026-12-29 outcome=SENT")
                .doesNotContain(SECRET_SUMMARY)
                .doesNotContain("Plan & <review>");
    }

    @Test
    void failedSendSavesNothing() {
        stubQuotaAndReads();
        doThrow(new IllegalStateException("smtp down " + SECRET_SUMMARY))
                .when(emailSender).send(any());

        ResponseStatusException error = org.assertj.core.api.Assertions.catchThrowableOfType(
                () -> service.send(EMPLOYEE_ID, validRequest()), ResponseStatusException.class);
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        verify(historyRepository, never()).save(any());
        assertThat(String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList()))
                .doesNotContain(SECRET_SUMMARY)
                .doesNotContain("smtp down");
    }

    @Test
    void failedHistorySaveStillReturnsSuccessWithWarningAndRetryDoesNotResend() {
        stubSuccessfulSend();
        doThrow(new IllegalStateException("db down " + SECRET_SUMMARY))
                .when(historyRepository).save(any());

        WorkReportSendResponse first = service.send(EMPLOYEE_ID, validRequest());
        assertThat(first.status()).isEqualTo("SENT");
        assertThat(first.warning()).isEqualTo(EmployeeWorkReportEmailService.HISTORY_SAVE_WARNING);
        verify(emailSender, times(1)).send(any());

        // Retry with same one-time token: history save succeeds, no second email.
        doAnswer(invocation -> invocation.getArgument(0)).when(historyRepository).save(any());
        WorkReportSendResponse retry = service.send(EMPLOYEE_ID, validRequest());
        assertThat(retry.status()).isEqualTo("SENT");
        assertThat(retry.warning()).isNull();
        verify(emailSender, times(1)).send(any());
        verify(historyRepository, times(2)).save(any());
        assertThat(String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList()))
                .doesNotContain(SECRET_SUMMARY);
    }

    @Test
    void responds503WhenEmailDisabledAndNeverSends() {
        service = new ServiceBuilder().emailEnabled(false).build();
        ResponseStatusException error = assertThrowsService(validRequest());
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(error.getReason()).isEqualTo("Email is not enabled");
        verify(emailSender, never()).send(any());
        verify(historyRepository, never()).save(any());
        assertNoContentInLogs();
    }

    @Test
    void responds503WhenRecipientMissing() {
        service = new ServiceBuilder().recipient("").build();
        ResponseStatusException error = assertThrowsService(validRequest());
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(error.getReason()).isEqualTo("Work report mailbox is not configured");
        verify(emailSender, never()).send(any());
        verify(historyRepository, never()).save(any());
    }

    @Test
    void quotaCountsStoredHistoryRowsPlusSentDeliveries() {
        stubQuotaAndReads();
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(historyRepository.countBySentAtUtcBetween(any(), any())).thenReturn(2L);
        doAnswer(invocation -> invocation.getArgument(0)).when(historyRepository).save(any());

        ResponseStatusException error = assertThrowsService(validRequest());
        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(error.getReason()).contains("Daily email limit");
        verify(emailSender, never()).send(any());
    }

    @Test
    void validationRejectsBadDatesSummaryPlanStatusTokenAndHeaderInjection() {
        assertValidation(new EmployeeWorkReportSendRequest(TODAY.plusDays(1), TOKEN, SECRET_SUMMARY, "", List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY.minusDays(8), TOKEN, SECRET_SUMMARY, "", List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, "", SECRET_SUMMARY, "", List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "   ", "", List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "a".repeat(2001), "", List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "ok", "a".repeat(2001), List.of()));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "ok", "",
                List.of(new EmployeeWorkReportSendRequest.Item("Task", null, null, 10, "", null))));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "ok", "",
                List.of(new EmployeeWorkReportSendRequest.Item("Task", null, null, 10, "", "UNKNOWN"))));
        assertValidation(new EmployeeWorkReportSendRequest(TODAY, TOKEN, "ok", "",
                List.of(new EmployeeWorkReportSendRequest.Item("Task", null, null, -1, "", "DONE"))));
        verify(emailSender, never()).send(any());
        verifyNoRepositoryWrites();
    }

    @Test
    void rejectsHeaderInjectionInEmployeeCode() {
        stubQuotaAndReads();
        EmployeeAccount injected = employee();
        injected.setEmployeeCode("EMP-42\r\nBcc: attacker@example.test");
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(injected));

        assertThatThrownBy(() -> service.send(EMPLOYEE_ID, validRequest()))
                .isInstanceOf(WorkReportValidationException.class);
        verify(emailSender, never()).send(any());
    }

    @Test
    void worksWithoutAnActiveTransactionAndDoesNotStartOne() {
        stubSuccessfulSend();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            assertThat(TransactionSynchronizationManager.isSynchronizationActive()).isFalse();
            return null;
        }).when(emailSender).send(any());

        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        service.send(EMPLOYEE_ID, validRequest());
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertNoContentInLogs();
    }

    @Test
    void trackedTasksReturnsCompanyTodayAndTrackedMinutesWithSystemStatus() {
        when(taskTimerRepository.findDailyTimerRows(eq(EMPLOYEE_ID), any(), any()))
                .thenReturn(List.of(row("My task", "Core", TaskPriority.MEDIUM,
                        TaskAssignmentStatus.DONE, 9L, TODAY.atTime(9, 0), TODAY.atTime(10, 0))));

        TrackedTasksResponse result = service.trackedTasks(EMPLOYEE_ID, null);

        assertThat(result.today()).isEqualTo(TODAY);
        assertThat(result.reportDate()).isEqualTo(TODAY);
        assertThat(result.tasks()).containsExactly(new TrackedTasksResponse.TrackedTask(
                "My task", "Core", "MEDIUM", "DONE", 9L, 60));
        verifyNoRepositoryWrites();
    }

    private EmployeeWorkReportSendRequest validRequest() {
        return new EmployeeWorkReportSendRequest(TODAY, TOKEN, SECRET_SUMMARY,
                "Plan & <review> tomorrow",
                List.of(new EmployeeWorkReportSendRequest.Item("Fix <login> & bug", "Core", "HIGH", 45,
                        "note with \"quotes\" and <tags>", "COMPLETED")));
    }

    private void stubQuotaAndReads() {
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(historyRepository.countBySentAtUtcBetween(any(), any())).thenReturn(0L);
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee()));
        when(taskTimerRepository.findDailyTimerRows(eq(EMPLOYEE_ID), any(), any())).thenReturn(List.of());
        when(attendanceReader.read(eq(EMPLOYEE_ID), eq(TODAY), eq(NOW)))
                .thenReturn(WorkReportAttendanceReader.AttendanceData.none());
        when(attendanceReader.sentTime(NOW)).thenReturn("29 Dec 2026, 09:30 Asia/Kolkata");
    }

    private void stubSuccessfulSend() {
        stubQuotaAndReads();
        when(taskTimerRepository.findDailyTimerRows(eq(EMPLOYEE_ID), any(), any()))
                .thenReturn(List.of(row("Fix <login> & bug", "Platform", TaskPriority.HIGH,
                        TaskAssignmentStatus.IN_PROGRESS, 11L,
                        TODAY.atTime(9, 0), TODAY.atTime(10, 30))));
        when(attendanceReader.read(eq(EMPLOYEE_ID), eq(TODAY), eq(NOW)))
                .thenReturn(new WorkReportAttendanceReader.AttendanceData(
                        true, "General Shift (09:00 - 18:00)", "09:02", "18:15", List.of(),
                        "9h 13m", "1h 00m", "8h 13m", "0h 02m", "0h 13m"));
        doAnswer(invocation -> invocation.getArgument(0)).when(historyRepository).save(any());
    }

    private ResponseStatusException assertThrowsService(EmployeeWorkReportSendRequest request) {
        return org.assertj.core.api.Assertions.catchThrowableOfType(
                () -> service.send(EMPLOYEE_ID, request), ResponseStatusException.class);
    }

    private void assertValidation(EmployeeWorkReportSendRequest request) {
        assertThatThrownBy(() -> service.send(EMPLOYEE_ID, request))
                .isInstanceOf(WorkReportValidationException.class);
    }

    private void verifyNoRepositoryWrites() {
        verify(employeeAccountRepository, never()).save(any());
        verify(employeeAccountRepository, never()).saveAndFlush(any());
        verify(taskTimerRepository, never()).save(any());
        verify(deliveryRepository, never()).save(any());
        verify(deliveryRepository, never()).saveAndFlush(any());
        verify(historyRepository, never()).save(any());
    }

    private void assertNoContentInLogs() {
        assertThat(String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList()))
                .doesNotContain(SECRET_SUMMARY);
    }

    private EmployeeAccount employee() {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(EMPLOYEE_ID);
        account.setEmployeeCode("EMP-42");
        account.setEmail("employee@example.test");
        account.setFirstName("Ada <script>");
        account.setLastName("Lovelace");
        account.setDepartment("Engineering");
        account.setDesignation("Developer");
        return account;
    }

    private TaskTimerRepository.DailyTaskTimerRow row(String title, String project, TaskPriority priority,
                                                      TaskAssignmentStatus status, Long assignmentId,
                                                      LocalDateTime start, LocalDateTime end) {
        return new TaskTimerRepository.DailyTaskTimerRow() {
            @Override public String getTitle() { return title; }
            @Override public String getProjectName() { return project; }
            @Override public TaskPriority getPriority() { return priority; }
            @Override public TaskAssignmentStatus getAssignmentStatus() { return status; }
            @Override public Long getAssignmentId() { return assignmentId; }
            @Override public LocalDateTime getStartedAtUtc() { return start; }
            @Override public LocalDateTime getEndedAtUtc() { return end; }
        };
    }

    private final class ServiceBuilder {
        private boolean emailEnabled = true;
        private String recipient = "reports@example.test";

        ServiceBuilder emailEnabled(boolean value) { this.emailEnabled = value; return this; }
        ServiceBuilder recipient(String value) { this.recipient = value; return this; }

        EmployeeWorkReportEmailService build() {
            Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
            AmsSecurityProperties properties = new AmsSecurityProperties(
                    new AmsSecurityProperties.Session(Duration.ofHours(8)),
                    new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                    new AmsSecurityProperties.Password(12),
                    new AmsSecurityProperties.Cors(List.of("http://localhost:5173"))
            );
            EmailTemplates templates = new EmailTemplates("Asia/Kolkata", "https://ams.example.test",
                    new PasswordPolicy(properties));
            return new EmployeeWorkReportEmailService(
                    emailSender, templates,
                    employeeAccountRepository, taskTimerRepository, deliveryRepository,
                    historyRepository, attendanceReader,
                    new CompanyPeriodResolver(clock, "Asia/Kolkata"), clock,
                    emailEnabled, recipient, "Likers", 2, 7, 5);
        }
    }
}
