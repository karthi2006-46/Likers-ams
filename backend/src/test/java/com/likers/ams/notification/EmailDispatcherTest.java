package com.likers.ams.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailDispatcherTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock private NotificationDeliveryRepository deliveryRepository;
    @Mock private EmailSender emailSender;
    @Mock private EmailTemplates emailTemplates;
    @Mock private TransientEmailBodyStore transientBodyStore;

    private EmailDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = new EmailDispatcher(
                deliveryRepository,
                emailSender,
                emailTemplates,
                transientBodyStore,
                Clock.fixed(NOW, ZoneOffset.UTC),
                "Asia/Kolkata",
                2,
                true
        );
    }

    @Test
    void sendsAPendingEmailAndMarksItSent() {
        NotificationDelivery delivery = delivery("ATTENDANCE", 0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(emailTemplates.from(delivery.getNotification()))
                .thenReturn(new EmailMessage("employee@example.test", "Subject", "Text", "<p>Html</p>"));

        dispatcher.dispatch();

        verify(emailSender).send(any(EmailMessage.class));
        verify(deliveryRepository).save(delivery);
        org.assertj.core.api.Assertions.assertThat(delivery.getStatus())
                .isEqualTo(NotificationDeliveryStatus.SENT);
        org.assertj.core.api.Assertions.assertThat(delivery.getSentAtUtc())
                .isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    @Test
    void stopsAtTheDailyQuotaAndLeavesDeliveriesPending() {
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(2L);

        dispatcher.dispatch();

        verify(emailSender, never()).send(any());
        verify(deliveryRepository, never()).save(any());
    }

    @Test
    void sendsCriticalNotificationsFirst() {
        dispatcher = new EmailDispatcher(
                deliveryRepository, emailSender, emailTemplates, transientBodyStore,
                Clock.fixed(NOW, ZoneOffset.UTC), "Asia/Kolkata", 1, true);
        NotificationDelivery normal = delivery("TASK", 0);
        NotificationDelivery critical = delivery("ATTENDANCE", 0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(normal, critical));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(emailTemplates.from(any())).thenReturn(new EmailMessage("to@test", "s", "t", "h"));

        dispatcher.dispatch();

        verify(emailSender).send(any(EmailMessage.class));
        verify(emailTemplates).from(critical.getNotification());
        verify(emailTemplates, never()).from(normal.getNotification());
    }

    @Test
    void aFailingSenderIsRetriedAndMarkedFailedAfterFiveAttempts() {
        NotificationDelivery delivery = delivery("ATTENDANCE", 4);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(emailTemplates.from(any())).thenReturn(new EmailMessage("to@test", "s", "t", "h"));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        dispatcher.dispatch();

        org.assertj.core.api.Assertions.assertThat(delivery.getAttempts()).isEqualTo(5);
        org.assertj.core.api.Assertions.assertThat(delivery.getStatus())
                .isEqualTo(NotificationDeliveryStatus.FAILED);
        org.assertj.core.api.Assertions.assertThat(delivery.getLastError()).isEqualTo("IllegalStateException");
    }

    @Test
    void aMailOutageNeverThrows() {
        NotificationDelivery delivery = delivery("ATTENDANCE", 0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(emailTemplates.from(any())).thenReturn(new EmailMessage("to@test", "s", "t", "h"));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        assertThatCode(() -> dispatcher.dispatch()).doesNotThrowAnyException();

        org.assertj.core.api.Assertions.assertThat(delivery.getStatus())
                .isEqualTo(NotificationDeliveryStatus.PENDING);
        org.assertj.core.api.Assertions.assertThat(delivery.getAttempts()).isEqualTo(1);
    }

    @Test
    void doesNothingWhenEmailDeliveryIsDisabled() {
        EmailDispatcher disabled = new EmailDispatcher(
                deliveryRepository, emailSender, emailTemplates, transientBodyStore,
                Clock.fixed(NOW, ZoneOffset.UTC), "Asia/Kolkata", 90, false);

        disabled.dispatch();

        verifyNoInteractions(deliveryRepository, emailSender);
    }

    @Test
    void welcomeEmailUsesTransientBodyAndRemovesItAfterSending() {
        NotificationDelivery delivery = delivery("ACCOUNT", 0);
        delivery.getNotification().setIdempotencyKey("WELCOME:42");
        EmailMessage transientBody = new EmailMessage(
                "employee@example.test", "Welcome", "temp secret", "<p>temp secret</p>");
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(java.util.Optional.of(transientBody));

        dispatcher.dispatch();

        verify(emailSender).send(transientBody);
        verify(emailTemplates, never()).from(any());
        verify(transientBodyStore).remove(delivery.getId());
        org.assertj.core.api.Assertions.assertThat(delivery.getStatus())
                .isEqualTo(NotificationDeliveryStatus.SENT);
    }

    @Test
    void welcomeEmailWithoutTransientBodyFailsWithBodyExpiredAndDoesNotSend() {
        NotificationDelivery welcome = delivery("ACCOUNT", 0);
        welcome.getNotification().setIdempotencyKey("WELCOME:42");
        NotificationDelivery otherPending = delivery("TASK", 0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(welcome, otherPending));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(welcome.getId())).thenReturn(java.util.Optional.empty());
        when(emailTemplates.from(otherPending.getNotification()))
                .thenReturn(new EmailMessage("to@test", "s", "t", "h"));

        dispatcher.dispatch();

        org.assertj.core.api.Assertions.assertThat(welcome.getStatus())
                .isEqualTo(NotificationDeliveryStatus.FAILED);
        org.assertj.core.api.Assertions.assertThat(welcome.getLastError()).isEqualTo("BODY_EXPIRED");
        org.assertj.core.api.Assertions.assertThat(otherPending.getStatus())
                .isEqualTo(NotificationDeliveryStatus.SENT);
        verify(emailSender, org.mockito.Mockito.times(1)).send(any(EmailMessage.class));
        verify(emailTemplates).from(otherPending.getNotification());
        verify(emailTemplates, never()).from(welcome.getNotification());
    }

    @Test
    void welcomeEmailKeepsTransientBodyDuringRetriesAndRemovesItOnPermanentFailure() {
        NotificationDelivery delivery = delivery("ACCOUNT", 4);
        delivery.getNotification().setIdempotencyKey("WELCOME:42");
        EmailMessage transientBody = new EmailMessage(
                "employee@example.test", "Welcome", "temp secret", "<p>temp secret</p>");
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(java.util.Optional.of(transientBody));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        dispatcher.dispatch();

        org.assertj.core.api.Assertions.assertThat(delivery.getStatus())
                .isEqualTo(NotificationDeliveryStatus.FAILED);
        org.assertj.core.api.Assertions.assertThat(delivery.getLastError()).isEqualTo("IllegalStateException");
        verify(transientBodyStore).remove(delivery.getId());
    }

    private NotificationDelivery delivery(String category, int attempts) {
        Notification notification = new Notification();
        notification.setCategory(category);
        notification.setTitle("Title");
        notification.setMessage("Message");
        NotificationDelivery delivery = new NotificationDelivery();
        delivery.setId(77L);
        delivery.setNotification(notification);
        delivery.setChannel(NotificationChannel.EMAIL);
        delivery.setStatus(NotificationDeliveryStatus.PENDING);
        delivery.setAttempts(attempts);
        return delivery;
    }
}
