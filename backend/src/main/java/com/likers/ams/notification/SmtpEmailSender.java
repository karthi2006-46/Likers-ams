package com.likers.ams.notification;

import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

/**
 * SMTP sender (Resend). The API key comes only from the environment through
 * spring.mail.password and is never logged.
 */
@Component
@ConditionalOnProperty(name = "ams.notifications.email.enabled", havingValue = "true")
public class SmtpEmailSender implements EmailSender {
    private final JavaMailSender mailSender;
    private final String from;

    public SmtpEmailSender(
            JavaMailSender mailSender,
            @Value("${ams.notifications.email.from:}") String from
    ) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public void send(EmailMessage message) {
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(from);
            helper.setTo(message.to());
            helper.setSubject(message.subject());
            if (message.replyTo() != null && !message.replyTo().isBlank()) {
                helper.setReplyTo(message.replyTo());
            }
            if (message.headers() != null) {
                for (var entry : message.headers().entrySet()) {
                    mime.addHeader(entry.getKey(), entry.getValue());
                }
            }
            helper.setText(message.textBody(), message.htmlBody());
            mailSender.send(mime);
        } catch (jakarta.mail.MessagingException exception) {
            throw new IllegalStateException("Email could not be prepared.", exception);
        }
    }
}
