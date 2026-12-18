package com.likers.ams.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Development/test sender: logs only a masked recipient and subject, never the body. */
@Component
@ConditionalOnProperty(
        name = "ams.notifications.email.enabled",
        havingValue = "false",
        matchIfMissing = true)
public class LogOnlyEmailSender implements EmailSender {
    private static final Logger log = LoggerFactory.getLogger(LogOnlyEmailSender.class);

    @Override
    public void send(EmailMessage message) {
        log.info("EMAIL (log-only) to={} subject={}", mask(message.to()), message.subject());
    }

    /** Keeps the domain for debugging but never writes the full address to a log. */
    static String mask(String email) {
        if (email == null) return "***";
        int at = email.indexOf('@');
        return at <= 0 ? "***" : "***" + email.substring(at);
    }
}
