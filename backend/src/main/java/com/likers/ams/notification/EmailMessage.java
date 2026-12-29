package com.likers.ams.notification;

/** One outgoing email. Bodies are plain text plus optional HTML. */
public record EmailMessage(String to, String subject, String textBody, String htmlBody) {
    /** Bodies can contain temporary passwords; never render them in logs or exceptions. */
    @Override
    public String toString() {
        return "EmailMessage[to=redacted, subject=redacted, body=redacted]";
    }
}
