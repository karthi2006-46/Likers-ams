package com.likers.ams.notification;

import java.util.Map;

/** One outgoing email. Bodies are plain text plus optional HTML, with optional headers. */
public record EmailMessage(
        String to,
        String subject,
        String textBody,
        String htmlBody,
        String replyTo,
        Map<String, String> headers
) {
    public EmailMessage(String to, String subject, String textBody, String htmlBody) {
        this(to, subject, textBody, htmlBody, null, Map.of());
    }

    /** Bodies can contain temporary passwords or report text; never render them in logs or exceptions. */
    @Override
    public String toString() {
        return "EmailMessage[to=redacted, subject=redacted, body=redacted]";
    }
}
