package com.likers.ams.notification;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** Plain-text and HTML email content with company-local times and a screen link. */
@Component
public class EmailTemplates {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");

    private final String companyTimeZone;
    private final String frontendBaseUrl;

    public EmailTemplates(
            @Value("${ams.company-time-zone:}") String companyTimeZone,
            @Value("${ams.notifications.email.frontend-base-url:http://localhost:5173}") String frontendBaseUrl
    ) {
        this.companyTimeZone = companyTimeZone;
        this.frontendBaseUrl = frontendBaseUrl;
    }

    public EmailMessage from(Notification notification) {
        String localTime = localTime(notification.getCreatedAtUtc());
        String link = linkFor(notification);
        String subject = "[Likers AMS] " + notification.getTitle();
        String text = notification.getTitle()
                + "\n\n" + notification.getMessage()
                + "\n\nTime: " + localTime
                + "\nOpen: " + link
                + "\n\nThis is an automated message. Please do not reply.";
        String html = "<p><strong>" + escape(notification.getTitle()) + "</strong></p>"
                + "<p>" + escape(notification.getMessage()) + "</p>"
                + "<p>Time: " + escape(localTime) + "<br/>"
                + "<a href=\"" + escape(link) + "\">Open in Likers AMS</a></p>"
                + "<p style=\"color:#64748b;font-size:12px\">This is an automated message. Please do not reply.</p>";
        return new EmailMessage(notification.getEmployee().getEmail(), subject, text, html);
    }

    private String localTime(LocalDateTime utc) {
        if (companyTimeZone == null || companyTimeZone.isBlank()) {
            return utc + " UTC";
        }
        ZoneId zone = ZoneId.of(companyTimeZone);
        var zoned = utc.atZone(ZoneOffset.UTC).withZoneSameInstant(zone);
        return TIME_FORMAT.format(zoned) + " " + zone.getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
    }

    private String linkFor(Notification notification) {
        String category = notification.getCategory() == null ? "" : notification.getCategory();
        boolean admin = notification.getEmployee().getRole() == com.likers.ams.auth.EmployeeRole.ADMIN;
        String path;
        if (category.startsWith("ATTENDANCE")) {
            path = admin ? "/team" : "/attendance";
        } else if (category.startsWith("ACCOUNT")) {
            path = "/profile";
        } else if (category.startsWith("LEAVE")) {
            path = "/leave";
        } else if (category.startsWith("TASK")) {
            path = admin ? "/tasks/manage" : "/tasks";
        } else if (category.startsWith("REPORT")) {
            path = "/reports";
        } else {
            path = "/notifications";
        }
        return frontendBaseUrl + path;
    }

    private String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}
