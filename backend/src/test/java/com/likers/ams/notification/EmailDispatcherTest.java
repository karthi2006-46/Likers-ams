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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmailDispatcherTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final EmailMessage TRANSIENT_BODY = new EmailMessage(
            "employee@example.test", "Welcome", "temp secret", "<p>temp secret</p>");

    @Mock private NotificationDeliveryRepository deliveryRepository;
    @Mock private EmailSender emailSender;
    @Mock private TransientEmailBodyStore transientBodyStore;

    private EmailDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        dispatcher = dispatcher(2, true, "WELCOME");
    }

    private EmailDispatcher dispatcher(int dailyLimit, boolean emailEnabled, String allowedKinds) {
        return new EmailDispatcher(
                deliveryRepository, emailSender, transientBodyStore,
                Clock.fixed(NOW, ZoneOffset.UTC), "Asia/Kolkata", dailyLimit, emailEnabled, allowedKinds);
    }

    @Test
    void sendsAPendingWelcomeEmailAndMarksItSent() {
        NotificationDelivery delivery = welcomeDelivery(0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(Optional.of(TRANSIENT_BODY));

        dispatcher.dispatch();

        verify(emailSender).send(TRANSIENT_BODY);
        verify(transientBodyStore).remove(delivery.getId());
        verify(deliveryRepository).save(delivery);
        assertThat(delivery.getStatus()).isEqualTo(NotificationDeliveryStatus.SENT);
        assertThat(delivery.getSentAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    @Test
    void ignoresEveryNonWelcomePendingEmailDeliveryWithoutSendingRetryingCountingOrModifyingIt() {
        NotificationDelivery oldPending = nonWelcomeDelivery("ATTENDANCE", "ATTENDANCE_LATE:42:2026-12-05", 0);
        NotificationDelivery welcome = welcomeDelivery(0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(oldPending, welcome));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(welcome.getId())).thenReturn(Optional.of(TRANSIENT_BODY));

        dispatcher.dispatch();

        verify(emailSender).send(TRANSIENT_BODY);
        assertThat(oldPending.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
        assertThat(oldPending.getAttempts()).isZero();
        assertThat(oldPending.getLastError()).isNull();
        verify(transientBodyStore, org.mockito.Mockito.times(1)).get(any());
        verify(deliveryRepository, never()).save(oldPending);
    }

    @Test
    void doesNotSendAnyNonWelcomeDeliveryWhenAllowedKindIsEmpty() {
        NotificationDelivery oldPending = nonWelcomeDelivery("ACCOUNT", "PASSWORD_CHANGED:42:1", 0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(oldPending));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);

        dispatcher(1, true, "").dispatch();

        verifyNoInteractions(emailSender, transientBodyStore);
        verify(deliveryRepository, never()).save(any());
        assertThat(oldPending.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
    }

    @Test
    void stopsAtTheDailyQuotaAndLeavesWelcomeDeliveriesPending() {
        NotificationDelivery welcome = welcomeDelivery(0);
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(2L);

        dispatcher.dispatch();

        verify(emailSender, never()).send(any());
        verify(deliveryRepository, never()).save(any());
        assertThat(welcome.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
    }

    @Test
    void aFailingSenderIsRetriedAndMarkedFailedAfterFiveAttempts() {
        NotificationDelivery delivery = welcomeDelivery(4);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(Optional.of(TRANSIENT_BODY));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        dispatcher.dispatch();

        assertThat(delivery.getAttempts()).isEqualTo(5);
        assertThat(delivery.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(delivery.getLastError()).isEqualTo("IllegalStateException");
        verify(transientBodyStore).remove(delivery.getId());
    }

    @Test
    void aMailOutageNeverThrows() {
        NotificationDelivery delivery = welcomeDelivery(0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(Optional.of(TRANSIENT_BODY));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        assertThatCode(() -> dispatcher.dispatch()).doesNotThrowAnyException();

        assertThat(delivery.getStatus()).isEqualTo(NotificationDeliveryStatus.PENDING);
        assertThat(delivery.getAttempts()).isEqualTo(1);
        verify(transientBodyStore, never()).remove(delivery.getId());
    }

    @Test
    void doesNothingWhenEmailDeliveryIsDisabled() {
        dispatcher(90, false, "WELCOME").dispatch();
        verifyNoInteractions(deliveryRepository, emailSender, transientBodyStore);
    }

    @Test
    void welcomeEmailWithoutTransientBodyFailsWithBodyExpiredAndDoesNotSend() {
        NotificationDelivery welcome = welcomeDelivery(0);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(welcome));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(welcome.getId())).thenReturn(Optional.empty());

        dispatcher.dispatch();

        assertThat(welcome.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(welcome.getLastError()).isEqualTo("BODY_EXPIRED");
        verify(emailSender, never()).send(any());
    }

    @Test
    void welcomeEmailKeepsTransientBodyDuringRetriesAndRemovesItOnPermanentFailure() {
        NotificationDelivery delivery = welcomeDelivery(4);
        when(deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.PENDING), any(Pageable.class)))
                .thenReturn(List.of(delivery));
        when(deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                eq(NotificationChannel.EMAIL), eq(NotificationDeliveryStatus.SENT), any(), any()))
                .thenReturn(0L);
        when(transientBodyStore.get(delivery.getId())).thenReturn(Optional.of(TRANSIENT_BODY));
        doThrow(new IllegalStateException("smtp down")).when(emailSender).send(any());

        dispatcher.dispatch();

        assertThat(delivery.getStatus()).isEqualTo(NotificationDeliveryStatus.FAILED);
        assertThat(delivery.getLastError()).isEqualTo("IllegalStateException");
        verify(transientBodyStore).remove(delivery.getId());
    }

    private NotificationDelivery welcomeDelivery(int attempts) {
        return nonWelcomeDelivery("ACCOUNT", "WELCOME:42", attempts);
    }

    private NotificationDelivery nonWelcomeDelivery(String category, String key, int attempts) {
        Notification notification = new Notification();
        notification.setCategory(category);
        notification.setTitle("Title");
        notification.setMessage("Message");
        notification.setIdempotencyKey(key);
        NotificationDelivery delivery = new NotificationDelivery();
        delivery.setId(77L);
        delivery.setNotification(notification);
        delivery.setChannel(NotificationChannel.EMAIL);
        delivery.setStatus(NotificationDeliveryStatus.PENDING);
        delivery.setAttempts(attempts);
        return delivery;
    }
}
