package com.likers.ams.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory, short-lived storage for email bodies that must never be persisted
 * (welcome emails contain an admin-supplied temporary password). Keyed by
 * notification_delivery.id; entries are removed on send, permanent failure or
 * TTL expiry. Not serializable, not cached elsewhere, never logs bodies.
 */
@Component
public final class TransientEmailBodyStore {
    private static final Logger log = LoggerFactory.getLogger(TransientEmailBodyStore.class);

    private final Map<Long, Entry> bodies = new ConcurrentHashMap<>();
    private final Clock clock;
    private final Duration ttl;

    public TransientEmailBodyStore(
            Clock clock,
            @Value("${ams.notifications.email.transient-body-ttl-minutes:15}") long ttlMinutes
    ) {
        this.clock = clock;
        this.ttl = Duration.ofMinutes(Math.max(1, ttlMinutes));
    }

    public void put(Long deliveryId, EmailMessage message) {
        bodies.put(deliveryId, new Entry(message, clock.instant().plus(ttl)));
    }

    /** Returns the body only while fresh; evicts and logs the id (never the body) when expired. */
    public Optional<EmailMessage> get(Long deliveryId) {
        Entry entry = bodies.get(deliveryId);
        if (entry == null) {
            return Optional.empty();
        }
        if (!clock.instant().isBefore(entry.expiresAt)) {
            bodies.remove(deliveryId, entry);
            log.warn("Transient email body for delivery {} expired before dispatch", deliveryId);
            return Optional.empty();
        }
        return Optional.of(entry.message);
    }

    public void remove(Long deliveryId) {
        bodies.remove(deliveryId);
    }

    @Override
    public String toString() {
        return "TransientEmailBodyStore[redacted]";
    }

    private static final class Entry {
        private final EmailMessage message;
        private final Instant expiresAt;

        private Entry(EmailMessage message, Instant expiresAt) {
            this.message = message;
            this.expiresAt = expiresAt;
        }

        @Override
        public String toString() {
            return "Entry[redacted]";
        }
    }
}
