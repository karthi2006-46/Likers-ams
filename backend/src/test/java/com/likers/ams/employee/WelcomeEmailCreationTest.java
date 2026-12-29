package com.likers.ams.employee;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.employee.api.EmployeeCreateRequest;
import com.likers.ams.employee.api.EmployeeResponse;
import com.likers.ams.notification.EmailDispatcher;
import com.likers.ams.notification.EmailMessage;
import com.likers.ams.notification.EmailSender;
import com.likers.ams.notification.EmailTemplates;
import com.likers.ams.notification.Notification;
import com.likers.ams.notification.NotificationChannel;
import com.likers.ams.notification.NotificationDelivery;
import com.likers.ams.notification.NotificationDeliveryRepository;
import com.likers.ams.notification.NotificationDeliveryStatus;
import com.likers.ams.notification.NotificationPreferenceRepository;
import com.likers.ams.notification.NotificationRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.notification.TransientEmailBodyStore;
import com.likers.ams.notification.WelcomeEmailService;
import com.likers.ams.notification.api.WelcomeEmailStatusResponse;
import com.likers.ams.security.AmsSecurityProperties;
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
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Mock-only coverage of the E1 welcome email flow (no SMTP, no real mailbox, no DB). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WelcomeEmailCreationTest {
    private static final Long ADMIN_ID = 7L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long NOTIFICATION_ID = 7L;
    private static final Long EMAIL_DELIVERY_ID = 101L;
    private static final String PASSWORD = "Te<m>p&\"'assphrase";
    private static final String LOGIN_ID = "<login&id>";

    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private AuditLogService auditLogService;
    @Mock private SessionRegistry sessionRegistry;
    @Mock private NotificationRepository notificationRepository;
    @Mock private NotificationDeliveryRepository deliveryRepository;
    @Mock private NotificationPreferenceRepository preferenceRepository;
    @Mock private EmailSender emailSender;

    private MutableClock clock;
    private PasswordPolicy passwordPolicy;
    private EmailTemplates emailTemplates;
    private TransientEmailBodyStore bodyStore;
    private NotificationService notificationService;
    private WelcomeEmailService welcomeEmailService;
    private EmployeeManagementService employeeManagementService;
    private EmailDispatcher dispatcher;
    private Notification savedNotification;
    private NotificationDelivery emailDelivery;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        AmsSecurityProperties properties = new AmsSecurityProperties(
                new AmsSecurityProperties.Session(Duration.ofHours(8)),
                new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                new AmsSecurityProperties.Password(14),
                new AmsSecurityProperties.Cors(List.of("http://localhost:5173"))
        );
        passwordPolicy = new PasswordPolicy(properties);
        emailTemplates = new EmailTemplates("Asia/Kolkata", "https://ams.example.test/", passwordPolicy);
        bodyStore = new TransientEmailBodyStore(clock, 15);
        notificationService = new NotificationService(
                notificationRepository, employeeAccountRepository, deliveryRepository,
                preferenceRepository, clock);
        welcomeEmailService = new WelcomeEmailService(
                notificationService, notificationRepository, deliveryRepository,
                emailTemplates, bodyStore, true, "noreply@example.test");
        employeeManagementService = new EmployeeManagementService(
                employeeAccountRepository, passwordEncoder, passwordPolicy,
                auditLogService, sessionRegistry, welcomeEmailService, clock);
        dispatcher = new EmailDispatcher(
                deliveryRepository, emailSender, emailTemplates, bodyStore,
                clock, "Asia/Kolkata", 2, true);

        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(logAppender);
    }

    @Test
    void buildsWelcomeEmailFromRealRulesAndPersistsNoPasswordAnywhere() {
        prepareSuccessfulSave();

        EmployeeResponse response = employeeManagementService.create(createRequest(), ADMIN_ID);

        ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(notificationCaptor.capture());
        Notification persistedNotification = notificationCaptor.getValue();
        assertThat(persistedNotification.getTitle()).doesNotContain(PASSWORD);
        assertThat(persistedNotification.getMessage()).doesNotContain(PASSWORD);
        assertThat(persistedNotification.getIdempotencyKey()).isEqualTo("WELCOME:" + EMPLOYEE_ID);

        ArgumentCaptor<NotificationDelivery> deliveryCaptor = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository, times(2)).save(deliveryCaptor.capture());
        for (NotificationDelivery delivery : deliveryCaptor.getAllValues()) {
            assertThat(String.valueOf(delivery.getLastError())).doesNotContain(PASSWORD);
        }

        ArgumentCaptor<Map<String, Object>> auditCaptor = ArgumentCaptor.forClass(Map.class);
        verify(auditLogService).record(eq(ADMIN_ID), eq("EMPLOYEE_CREATED"), eq("EMPLOYEE"),
                eq(EMPLOYEE_ID.toString()), eq(null), auditCaptor.capture());
        assertThat(auditCaptor.getValue().toString()).doesNotContain(PASSWORD);
        assertThat(response.toString()).doesNotContain(PASSWORD);

        dispatcher.dispatch();

        ArgumentCaptor<EmailMessage> messageCaptor = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(messageCaptor.capture());
        EmailMessage sent = messageCaptor.getValue();
        assertThat(sent.to()).isEqualTo("employee@example.test");
        assertThat(sent.subject()).doesNotContain(PASSWORD);
        assertThat(sent.textBody())
                .contains("Hello Ada <script> O'Brien & Co,")
                .contains("https://ams.example.test")
                .contains("Login ID: " + LOGIN_ID)
                .contains("Temporary password: " + PASSWORD)
                .contains("Password rules: At least 14 characters and at most 72 UTF-8 bytes.")
                .contains("Do not share this password with anyone.")
                .contains("Delete this email after changing your password.")
                .contains("If sign-in fails, contact your administrator.");
        assertThat(sent.htmlBody())
                .contains("Ada &lt;script&gt; O&#39;Brien &amp; Co")
                .contains("&lt;login&amp;id&gt;")
                .contains("Te&lt;m&gt;p&amp;&quot;&#39;assphrase")
                .doesNotContain("<script>");
        assertThat(emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.SENT);
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isEmpty();
        assertThat(welcomeEmailService.statusFor(EMPLOYEE_ID).message()).isNull();
        assertNoPasswordInLogs();
    }

    @Test
    void creationSucceedsWhenSendingFailsAndAdminStatusHasNoPassword() {
        prepareSuccessfulSave();
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        EmployeeResponse response = employeeManagementService.create(createRequest(), ADMIN_ID);
        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);

        for (int attempt = 0; attempt < 5; attempt++) {
            dispatcher.dispatch();
        }

        assertThat(emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isEmpty();
        WelcomeEmailStatusResponse status = welcomeEmailService.statusFor(EMPLOYEE_ID);
        assertThat(status.status()).isEqualTo("FAILED");
        assertThat(status.message()).isEqualTo(WelcomeEmailService.WELCOME_EMAIL_FAILURE_MESSAGE);
        assertThat(status.message()).doesNotContain(PASSWORD);
        assertNoPasswordInLogs();
    }

    @Test
    void disabledEmailSendsNothingAndKeepsCurrentAdminFlow() {
        prepareSuccessfulSave();
        welcomeEmailService = new WelcomeEmailService(
                notificationService, notificationRepository, deliveryRepository,
                emailTemplates, bodyStore, false, "noreply@example.test");
        employeeManagementService = new EmployeeManagementService(
                employeeAccountRepository, passwordEncoder, passwordPolicy,
                auditLogService, sessionRegistry, welcomeEmailService, clock);
        dispatcher = new EmailDispatcher(
                deliveryRepository, emailSender, emailTemplates, bodyStore,
                clock, "Asia/Kolkata", 2, false);

        EmployeeResponse response = employeeManagementService.create(createRequest(), ADMIN_ID);
        dispatcher.dispatch();

        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);
        verify(notificationRepository).save(any(Notification.class));
        verify(deliveryRepository).save(any(NotificationDelivery.class)); // IN_APP only
        verify(emailSender, never()).send(any());
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isEmpty();
        assertThat(welcomeEmailService.statusFor(EMPLOYEE_ID).status()).isEqualTo("NOT_SENT");
        assertThat(welcomeEmailService.statusFor(EMPLOYEE_ID).message()).isNull();
        assertNoPasswordInLogs();
    }

    @Test
    void exceptionLogContainsOnlyClassAndFiveFramesAndNeverSecrets() {
        prepareSuccessfulSave();
        String secret = "SECRET-EXCEPTION-MESSAGE-" + PASSWORD;
        when(notificationRepository.save(any(Notification.class)))
                .thenThrow(new IllegalStateException(secret));

        EmployeeResponse response = employeeManagementService.create(createRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);
        String logs = String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList());
        assertThat(logs)
                .contains("Welcome email preparation failed for employee 42: java.lang.IllegalStateException at ")
                .contains("com.likers.ams.notification.NotificationService.notifyEmployee:")
                .doesNotContain(secret)
                .doesNotContain(PASSWORD)
                .doesNotContain("Temporary password:");
        String warningLine = logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .filter(message -> message.contains("Welcome email preparation failed"))
                .findFirst().orElseThrow();
        String frames = warningLine.substring(warningLine.indexOf(" at ") + 4).trim();
        assertThat(frames.split(" <- ")).hasSizeLessThanOrEqualTo(5);
        assertThat(frames).matches("[a-zA-Z0-9_.$]+[.][a-zA-Z0-9_$]+[:][0-9-]+( <- [a-zA-Z0-9_.$]+[.][a-zA-Z0-9_$]+[:][0-9-]+)*");
    }

    @Test
    void missingFromAddressSkipsEmailWithOneLineLogAndNeverThrows() {
        prepareSuccessfulSave();
        welcomeEmailService = new WelcomeEmailService(
                notificationService, notificationRepository, deliveryRepository,
                emailTemplates, bodyStore, true, "");
        employeeManagementService = new EmployeeManagementService(
                employeeAccountRepository, passwordEncoder, passwordPolicy,
                auditLogService, sessionRegistry, welcomeEmailService, clock);

        EmployeeResponse response = employeeManagementService.create(createRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);
        verify(notificationRepository).save(any(Notification.class));
        verify(deliveryRepository).save(any(NotificationDelivery.class)); // IN_APP only
        verify(emailSender, never()).send(any());
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isEmpty();
        assertThat(String.join("\n", logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList()))
                .contains("Welcome email skipped for employee 42: email disabled or sender address not configured")
                .doesNotContain(PASSWORD);
        assertNoPasswordInLogs();
    }

    @Test
    void quotaGuardPreventsSendingAndKeepsDeliveryPending() {
        prepareSuccessfulSave();
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(2L);

        employeeManagementService.create(createRequest(), ADMIN_ID);
        dispatcher.dispatch();

        verify(emailSender, never()).send(any());
        assertThat(emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isPresent();
        assertNoPasswordInLogs();
    }

    @Test
    void expiredTransientBodyFailsOnlyTheWelcomeDeliveryWithBodyExpired() {
        prepareSuccessfulSave();
        employeeManagementService.create(createRequest(), ADMIN_ID);
        NotificationDelivery otherPending = new NotificationDelivery();
        otherPending.setId(202L);
        otherPending.setNotification(notificationWithKey("TASK:1"));
        otherPending.setChannel(NotificationChannel.EMAIL);
        otherPending.setStatus(NotificationDeliveryStatus.PENDING);
        org.mockito.Mockito.doReturn(List.of(emailDelivery, otherPending))
                .when(deliveryRepository).findByChannelAndStatusOrderByCreatedAtUtcAsc(
                        eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any());

        clock.advanceMinutes(16);
        dispatcher.dispatch();

        assertThat(emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(emailDelivery.getLastError()).isEqualTo(EmailDispatcher.BODY_EXPIRED);
        assertThat(otherPending.getStatus()).isEqualTo(NotificationDeliveryStatus.SENT);
        verify(emailSender, times(1)).send(any(EmailMessage.class));
        assertThat(bodyStore.get(EMAIL_DELIVERY_ID)).isEmpty();
        assertThat(welcomeEmailService.statusFor(EMPLOYEE_ID).message())
                .isEqualTo(WelcomeEmailService.WELCOME_EMAIL_FAILURE_MESSAGE);
        assertNoPasswordInLogs();
    }

    @Test
    void simulatedRestartWithEmptyHolderFailsTheWelcomeDeliveryWithBodyExpired() {
        prepareSuccessfulSave();
        employeeManagementService.create(createRequest(), ADMIN_ID);
        EmailDispatcher restartedDispatcher = new EmailDispatcher(
                deliveryRepository, emailSender, emailTemplates, new TransientEmailBodyStore(clock, 15),
                clock, "Asia/Kolkata", 2, true);

        restartedDispatcher.dispatch();

        verify(emailSender, never()).send(any());
        assertThat(emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(emailDelivery.getLastError()).isEqualTo(EmailDispatcher.BODY_EXPIRED);
        assertThat(welcomeEmailService.statusFor(EMPLOYEE_ID).message())
                .isEqualTo(WelcomeEmailService.WELCOME_EMAIL_FAILURE_MESSAGE);
        assertNoPasswordInLogs();
    }

    private void prepareSuccessfulSave() {
        when(passwordEncoder.encode(PASSWORD)).thenReturn("bcrypt-hash");
        when(employeeAccountRepository.save(any(EmployeeAccount.class))).thenAnswer(invocation -> {
            EmployeeAccount account = invocation.getArgument(0);
            account.setId(EMPLOYEE_ID);
            return account;
        });
        when(employeeAccountRepository.getReferenceById(EMPLOYEE_ID))
                .thenAnswer(invocation -> employeeById());
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(NOTIFICATION_ID);
            savedNotification = notification;
            return notification;
        });
        when(notificationRepository.findByEmployeeIdAndIdempotencyKey(EMPLOYEE_ID, "WELCOME:" + EMPLOYEE_ID))
                .thenAnswer(invocation -> Optional.ofNullable(savedNotification));
        when(deliveryRepository.save(any(NotificationDelivery.class))).thenAnswer(invocation -> {
            NotificationDelivery delivery = invocation.getArgument(0);
            if (delivery.getId() != null) {
                return delivery;
            }
            if (delivery.getChannel() == NotificationChannel.EMAIL) {
                delivery.setId(EMAIL_DELIVERY_ID);
                emailDelivery = delivery;
            } else {
                delivery.setId(100L);
            }
            return delivery;
        });
        when(deliveryRepository.findByNotification_IdAndChannel(NOTIFICATION_ID, NotificationChannel.EMAIL))
                .thenAnswer(invocation -> Optional.ofNullable(emailDelivery));
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any()))
                .thenAnswer(invocation -> emailDelivery == null
                        ? List.of() : List.of(emailDelivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
    }

    private EmployeeAccount employeeById() {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(EMPLOYEE_ID);
        account.setLoginId(LOGIN_ID);
        account.setEmail("employee@example.test");
        account.setFirstName("Ada <script>");
        account.setLastName("O'Brien & Co");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("bcrypt-hash");
        return account;
    }

    private Notification notificationWithKey(String key) {
        Notification notification = new Notification();
        notification.setId(99L);
        notification.setEmployee(employeeById());
        notification.setCategory("TASK");
        notification.setTitle("Task");
        notification.setMessage("Body");
        notification.setIdempotencyKey(key);
        notification.setCreatedAtUtc(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        return notification;
    }

    private EmployeeCreateRequest createRequest() {
        return new EmployeeCreateRequest(
                LOGIN_ID, "EMP-1", "employee@example.test", "Ada <script>", "O'Brien & Co",
                "Engineering", "Developer", PASSWORD
        );
    }

    private void assertNoPasswordInLogs() {
        List<String> messages = new ArrayList<>();
        for (ILoggingEvent event : logAppender.list) {
            messages.add(event.getFormattedMessage());
        }
        assertThat(String.join("\n", messages)).doesNotContain(PASSWORD);
    }

    private static final class MutableClock extends Clock {
        private Instant instant = Instant.parse("2026-12-05T10:00:00Z");
        private final ZoneId zone = ZoneOffset.UTC;

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId other) { return this; }
        @Override public Instant instant() { return instant; }
        void advanceMinutes(long minutes) { instant = instant.plus(Duration.ofMinutes(minutes)); }
    }
}
