package com.likers.ams.notification;

/** One outgoing email. Bodies are plain text plus optional HTML. */
public record EmailMessage(String to, String subject, String textBody, String htmlBody) {
}
