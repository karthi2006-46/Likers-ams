package com.likers.ams.notification;

import org.junit.jupiter.api.Test;

import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class TransientEmailBodyStoreTest {
    private static final String PASSWORD = "Temporary-Secret-Passphrase";

    @Test
    void evictsAfterTtlAndNeverExposesTheBodyInToStringOrSerialization() {
        MutableClock clock = new MutableClock();
        TransientEmailBodyStore store = new TransientEmailBodyStore(clock, 15);
        EmailMessage message = new EmailMessage(
                "employee@example.test", "Welcome", "Temporary password: " + PASSWORD, "<p>" + PASSWORD + "</p>");

        store.put(101L, message);
        assertThat(store.get(101L)).contains(message);
        assertThat(store.toString()).doesNotContain(PASSWORD);
        assertThat(store).isNotInstanceOf(Serializable.class);

        clock.advance(Duration.ofMinutes(15));
        assertThat(store.get(101L)).isEmpty();
    }

    @Test
    void removeDeletesTheBodyImmediately() {
        TransientEmailBodyStore store = new TransientEmailBodyStore(Clock.systemUTC(), 15);
        store.put(101L, new EmailMessage("employee@example.test", "Welcome", PASSWORD, PASSWORD));

        store.remove(101L);

        assertThat(store.get(101L)).isEmpty();
    }

    private static final class MutableClock extends Clock {
        private Instant instant = Instant.parse("2026-12-05T10:00:00Z");
        private final ZoneId zone = ZoneOffset.UTC;

        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId other) { return this; }
        @Override public Instant instant() { return instant; }
        void advance(Duration duration) { instant = instant.plus(duration); }
    }
}
