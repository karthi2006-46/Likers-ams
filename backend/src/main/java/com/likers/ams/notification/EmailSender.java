package com.likers.ams.notification;

/**
 * Provider abstraction. Implementations must never log credentials or message
 * bodies that could contain passwords or tokens.
 */
public interface EmailSender {
    void send(EmailMessage message);
}
