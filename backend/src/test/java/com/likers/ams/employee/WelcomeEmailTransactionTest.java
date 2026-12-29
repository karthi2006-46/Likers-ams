package com.likers.ams.employee;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.employee.api.EmployeeCreateRequest;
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
import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Reproduces the production failure with a REAL transaction manager and REAL
 * Spring transaction proxies (mocked DataSource/Connection and EmailSender, no
 * database and no SMTP). Employee creation runs inside a committed transaction;
 * the welcome notification must still be persisted exactly once afterward.
 */
class WelcomeEmailTransactionTest {
    private static final String PASSWORD = "Temporary-Secret-Passphrase";

    @Test
    void commitsWelcomeNotificationAndTransientBodyAfterEmployeeTransactionCommits() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            Map<String, Object> properties = new HashMap<>();
            properties.put("ams.notifications.email.enabled", "true");
            properties.put("ams.notifications.email.from", "noreply@example.test");
            properties.put("ams.notifications.email.frontend-base-url", "https://ams.example.test");
            properties.put("ams.company-time-zone", "Asia/Kolkata");
            properties.put("ams.security.password.minimum-length", "12");
            properties.put("ams.notifications.email.transient-body-ttl-minutes", "15");
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("welcome-test", properties));
            context.register(TestConfig.class);
            context.refresh();

            EmployeeManagementService service = context.getBean(EmployeeManagementService.class);
            NotificationRepository notificationRepository = context.getBean(NotificationRepository.class);
            NotificationDeliveryRepository deliveryRepository = context.getBean(NotificationDeliveryRepository.class);
            EmailSender emailSender = context.getBean(EmailSender.class);
            TransientEmailBodyStore bodyStore = context.getBean(TransientEmailBodyStore.class);
            PlatformTransactionManager txManager = context.getBean(PlatformTransactionManager.class);

            when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
                // A real JPA repository cannot persist through a committed EntityManager.
                EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager
                        .getResource(context.getBean(EntityManagerFactory.class));
                if (holder == null || !holder.getEntityManager().getTransaction().isActive()) {
                    throw new IllegalStateException("No active JPA transaction for EntityManager");
                }
                Notification notification = invocation.getArgument(0);
                notification.setId(7L);
                TestConfig.welcomeNotification = notification;
                return notification;
            });
            when(notificationRepository.findByEmployeeIdAndIdempotencyKey(6L, "WELCOME:6"))
                    .thenAnswer(invocation -> Optional.ofNullable(TestConfig.welcomeNotification));
            when(deliveryRepository.save(any(NotificationDelivery.class))).thenAnswer(invocation -> {
                NotificationDelivery delivery = invocation.getArgument(0);
                if (delivery.getId() == null) {
                    delivery.setId(delivery.getChannel() == NotificationChannel.EMAIL ? 101L : 100L);
                }
                if (delivery.getChannel() == NotificationChannel.EMAIL) {
                    TestConfig.emailDelivery = delivery;
                }
                return delivery;
            });
            when(deliveryRepository.findByNotification_IdAndChannel(7L, NotificationChannel.EMAIL))
                    .thenAnswer(invocation -> Optional.ofNullable(TestConfig.emailDelivery));
            when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                    eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                    .thenReturn(0L);
            when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                    eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any()))
                    .thenAnswer(invocation -> TestConfig.emailDelivery == null
                            ? List.of() : List.of(TestConfig.emailDelivery));

            EmployeeCreateRequest request = new EmployeeCreateRequest(
                    "employee-6", "EMP-6", "employee6@example.test", "Ada", "Lovelace",
                    "Engineering", "Developer", PASSWORD
            );

            new TransactionTemplate(txManager).executeWithoutResult(status -> service.create(request, 1L));

            ArgumentCaptor<Notification> notificationCaptor = ArgumentCaptor.forClass(Notification.class);
            verify(notificationRepository).save(notificationCaptor.capture());
            Notification welcome = notificationCaptor.getValue();
            assertThat(welcome.getIdempotencyKey()).isEqualTo("WELCOME:6");
            assertThat(welcome.getTitle() + welcome.getMessage()).doesNotContain(PASSWORD);
            assertThat(TestConfig.emailDelivery).isNotNull();
            assertThat(TestConfig.emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
            assertThat(bodyStore.get(101L)).isPresent();

            new EmailDispatcher(
                    deliveryRepository,
                    emailSender,
                    context.getBean(EmailTemplates.class),
                    bodyStore,
                    Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), ZoneOffset.UTC),
                    "Asia/Kolkata", 90, true
            ).dispatch();

            ArgumentCaptor<EmailMessage> messageCaptor = ArgumentCaptor.forClass(EmailMessage.class);
            verify(emailSender).send(messageCaptor.capture());
            assertThat(messageCaptor.getValue().textBody()).contains(PASSWORD);
            assertThat(TestConfig.emailDelivery.getStatus()).isEqualTo(NotificationDeliveryStatus.SENT);
            assertThat(bodyStore.get(101L)).isEmpty();
        }
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {
        static Notification welcomeNotification;
        static NotificationDelivery emailDelivery;

        @Bean
        EntityManagerFactory entityManagerFactory() {
            EntityManagerFactory factory = mock(EntityManagerFactory.class);
            when(factory.createEntityManager()).thenAnswer(invocation -> newEntityManager());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory entityManagerFactory) {
            return new JpaTransactionManager(entityManagerFactory);
        }

        /** Models a real JPA EntityManager: a completed transaction cannot be begun again. */
        private static EntityManager newEntityManager() {
            EntityManager entityManager = mock(EntityManager.class);
            EntityTransaction transaction = mock(EntityTransaction.class);
            java.util.concurrent.atomic.AtomicBoolean active = new java.util.concurrent.atomic.AtomicBoolean(false);
            java.util.concurrent.atomic.AtomicBoolean used = new java.util.concurrent.atomic.AtomicBoolean(false);
            java.util.concurrent.atomic.AtomicBoolean closed = new java.util.concurrent.atomic.AtomicBoolean(false);
            when(entityManager.getTransaction()).thenAnswer(invocation -> {
                if (closed.get()) {
                    throw new IllegalStateException("EntityManager is closed");
                }
                return transaction;
            });
            when(entityManager.isOpen()).thenAnswer(invocation -> !closed.get());
            when(transaction.isActive()).thenAnswer(invocation -> active.get());
            org.mockito.Mockito.doAnswer(invocation -> {
                if (used.getAndSet(true)) {
                    throw new IllegalStateException("Transaction already begun on this EntityManager");
                }
                active.set(true);
                return null;
            }).when(transaction).begin();
            org.mockito.Mockito.doAnswer(invocation -> {
                active.set(false);
                return null;
            }).when(transaction).commit();
            org.mockito.Mockito.doAnswer(invocation -> {
                active.set(false);
                return null;
            }).when(transaction).rollback();
            org.mockito.Mockito.doAnswer(invocation -> {
                closed.set(true);
                return null;
            }).when(entityManager).close();
            return entityManager;
        }

        @Bean
        EmployeeAccountRepository employeeAccountRepository() {
            EmployeeAccountRepository repository = mock(EmployeeAccountRepository.class);
            when(repository.save(any(EmployeeAccount.class))).thenAnswer(invocation -> {
                EmployeeAccount account = invocation.getArgument(0);
                account.setId(6L);
                return account;
            });
            return repository;
        }

        @Bean
        PasswordEncoder passwordEncoder() {
            PasswordEncoder encoder = mock(PasswordEncoder.class);
            when(encoder.encode(any())).thenReturn("bcrypt-hash");
            return encoder;
        }

        @Bean
        AmsSecurityProperties amsSecurityProperties() {
            return new AmsSecurityProperties(
                    new AmsSecurityProperties.Session(Duration.ofHours(8)),
                    new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                    new AmsSecurityProperties.Password(12),
                    new AmsSecurityProperties.Cors(List.of("http://localhost:5173"))
            );
        }

        @Bean
        PasswordPolicy passwordPolicy(AmsSecurityProperties properties) {
            return new PasswordPolicy(properties);
        }

        @Bean
        AuditLogService auditLogService() {
            return mock(AuditLogService.class);
        }

        @Bean
        SessionRegistry sessionRegistry() {
            return mock(SessionRegistry.class);
        }

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-29T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        NotificationRepository notificationRepository() {
            return mock(NotificationRepository.class);
        }

        @Bean
        NotificationDeliveryRepository notificationDeliveryRepository() {
            return mock(NotificationDeliveryRepository.class);
        }

        @Bean
        NotificationPreferenceRepository notificationPreferenceRepository() {
            return mock(NotificationPreferenceRepository.class);
        }

        @Bean
        EmailSender emailSender() {
            return mock(EmailSender.class);
        }

        @Bean
        EmailTemplates emailTemplates(
                @org.springframework.beans.factory.annotation.Value("${ams.company-time-zone:}") String zone,
                @org.springframework.beans.factory.annotation.Value("${ams.notifications.email.frontend-base-url:}") String baseUrl,
                PasswordPolicy policy
        ) {
            return new EmailTemplates(zone, baseUrl, policy);
        }

        @Bean
        TransientEmailBodyStore transientEmailBodyStore(
                Clock clock,
                @org.springframework.beans.factory.annotation.Value("${ams.notifications.email.transient-body-ttl-minutes:15}") long ttl
        ) {
            return new TransientEmailBodyStore(clock, ttl);
        }

        @Bean
        NotificationService notificationService(
                NotificationRepository notificationRepository,
                EmployeeAccountRepository employeeAccountRepository,
                NotificationDeliveryRepository deliveryRepository,
                NotificationPreferenceRepository preferenceRepository,
                Clock clock
        ) {
            return new NotificationService(notificationRepository, employeeAccountRepository,
                    deliveryRepository, preferenceRepository, clock);
        }

        @Bean
        WelcomeEmailService welcomeEmailService(
                NotificationService notificationService,
                NotificationRepository notificationRepository,
                NotificationDeliveryRepository deliveryRepository,
                EmailTemplates emailTemplates,
                TransientEmailBodyStore transientBodyStore
        ) {
            return new WelcomeEmailService(notificationService, notificationRepository, deliveryRepository,
                    emailTemplates, transientBodyStore, true, "noreply@example.test");
        }

        @Bean
        EmployeeManagementService employeeManagementService(
                EmployeeAccountRepository employeeAccountRepository,
                PasswordEncoder passwordEncoder,
                PasswordPolicy passwordPolicy,
                AuditLogService auditLogService,
                SessionRegistry sessionRegistry,
                WelcomeEmailService welcomeEmailService,
                Clock clock
        ) {
            return new EmployeeManagementService(employeeAccountRepository, passwordEncoder, passwordPolicy,
                    auditLogService, sessionRegistry, welcomeEmailService, clock);
        }
    }
}
