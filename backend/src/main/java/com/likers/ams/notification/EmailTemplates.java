package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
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
    public static final String WELCOME_SUBJECT = "[Likers AMS] Welcome - your account is ready";

    private final String companyTimeZone;
    private final String frontendBaseUrl;
    private final PasswordPolicy passwordPolicy;

    public EmailTemplates(
            @Value("${ams.company-time-zone:}") String companyTimeZone,
            @Value("${ams.notifications.email.frontend-base-url:http://localhost:5173}") String frontendBaseUrl,
            PasswordPolicy passwordPolicy
    ) {
        this.companyTimeZone = companyTimeZone;
        this.frontendBaseUrl = frontendBaseUrl;
        this.passwordPolicy = passwordPolicy;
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

    /**
     * Welcome email for a newly created employee. Contains the admin-supplied
     * temporary password; callers must keep the resulting EmailMessage in memory
     * only (never persist or log it). Password rules come from PasswordPolicy.
     */
    public EmailMessage welcome(EmployeeAccount account, String temporaryPassword) {
        String name = account.getFirstName() + " " + account.getLastName();
        String loginUrl = frontendBaseUrl == null ? "" : frontendBaseUrl.replaceAll("/+$", "");
        String rules = passwordPolicy.rulesDescription();

        String text = "Hello " + name + ",\n\n"
                + "Your Likers AMS account is ready.\n\n"
                + "Login URL: " + loginUrl + "\n"
                + "Login ID: " + account.getLoginId() + "\n"
                + "Temporary password: " + temporaryPassword + "\n\n"
                + "First-time sign-in steps:\n"
                + "1. Sign in to Likers AMS.\n"
                + "2. The system will ask you to set a new password.\n"
                + "3. Enter the temporary password above as your current password.\n"
                + "4. Choose a new password. Password rules: " + rules + "\n\n"
                + "Do not share this password with anyone.\n"
                + "Delete this email after changing your password.\n"
                + "If sign-in fails, contact your administrator.\n\n"
                + "This is an automated message. Please do not reply.";

        String html = "<div style=\"font-family:Arial,sans-serif;color:#1e293b;max-width:600px\">"
                + "<p>Hello " + escape(name) + ",</p>"
                + "<p>Your Likers AMS account is ready.</p>"
                + "<table cellpadding=\"6\" cellspacing=\"0\" style=\"border-collapse:collapse\">"
                + "<tr><td><strong>Login URL</strong></td><td><a href=\"" + escape(loginUrl)
                + "\">" + escape(loginUrl) + "</a></td></tr>"
                + "<tr><td><strong>Login ID</strong></td><td>" + escape(account.getLoginId()) + "</td></tr>"
                + "<tr><td><strong>Temporary password</strong></td><td>"
                + "<code>" + escape(temporaryPassword) + "</code></td></tr>"
                + "</table>"
                + "<p><strong>First-time sign-in steps</strong></p>"
                + "<ol>"
                + "<li>Sign in to Likers AMS.</li>"
                + "<li>The system will ask you to set a new password.</li>"
                + "<li>Enter the temporary password above as your current password.</li>"
                + "<li>Choose a new password. Password rules: " + escape(rules) + "</li>"
                + "</ol>"
                + "<p>Do not share this password with anyone.<br/>"
                + "Delete this email after changing your password.<br/>"
                + "If sign-in fails, contact your administrator.</p>"
                + "<p style=\"color:#64748b;font-size:12px\">This is an automated message. Please do not reply.</p>"
                + "</div>";
        return new EmailMessage(account.getEmail(), WELCOME_SUBJECT, text, html);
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
        boolean admin = notification.getEmployee().getRole() == EmployeeRole.ADMIN;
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
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
