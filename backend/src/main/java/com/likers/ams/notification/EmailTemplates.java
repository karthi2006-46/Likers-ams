package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    public record WorkReportAttendanceSection(
            boolean recorded,
            String scheduleLabel,
            String firstSignIn,
            String lastSignOut,
            List<String> sessions,
            String loginTime,
            String breakTime,
            String netWorkTime,
            String lateBy,
            String overtime
    ) {
    }

    public record WorkReportItemLine(
            String title,
            String project,
            String priority,
            String trackedTime,
            String status,
            String systemStatus,
            String note
    ) {
    }

    public record WorkReportEmailData(
            String companyName,
            String to,
            String replyTo,
            String employeeName,
            String employeeCode,
            String department,
            String designation,
            String employeeEmail,
            LocalDate reportDate,
            String sentTime,
            WorkReportAttendanceSection attendance,
            List<WorkReportItemLine> items,
            String totalTrackedTime,
            String summary,
            String tomorrowPlan
    ) {
    }

    private static final String FONT_STACK =
            "font-family:'Segoe UI',Arial,Helvetica,sans-serif";
    private static final String ACCENT = "#1d4ed8";
    private static final String INK = "#111827";
    private static final String MUTED = "#4b5563";
    private static final String BORDER = "#dbe2ea";

    /** Email-only daily work report (format v2): table layout, inline CSS only. */
    public EmailMessage workReportEmail(WorkReportEmailData data) {
        String dateText = data.reportDate().toString();
        String company = data.companyName() == null || data.companyName().isBlank()
                ? "AMS" : data.companyName();
        String subject = headerSafe("[AMS-WORK-REPORT] " + data.employeeCode() + " " + dateText);
        String preheader = "Daily Work Report for " + dateText + " - "
                + headerSafe(data.employeeName() == null ? "" : data.employeeName());

        String text = buildWorkReportText(data, company, dateText, subject);
        String html = buildWorkReportHtml(data, company, dateText, preheader);
        return new EmailMessage(headerSafe(data.to()), subject, text, html,
                headerSafe(data.replyTo()), Map.of("X-AMS-Report", "1"));
    }

    private String buildWorkReportText(WorkReportEmailData data, String company, String dateText, String subject) {
        StringBuilder text = new StringBuilder();
        text.append("Daily Work Report\n")
                .append(subject).append('\n')
                .append("Sent: ").append(headerSafe(data.sentTime())).append('\n')
                .append("Company: ").append(headerSafe(company)).append("\n\n")
                .append("EMPLOYEE\n")
                .append("  Name: ").append(headerSafe(data.employeeName())).append('\n')
                .append("  Employee code: ").append(headerSafe(data.employeeCode())).append('\n')
                .append("  Department: ").append(headerSafe(data.department())).append('\n')
                .append("  Designation: ").append(headerSafe(data.designation())).append('\n')
                .append("  Email: ").append(headerSafe(data.employeeEmail())).append("\n\n")
                .append("ATTENDANCE\n");
        WorkReportAttendanceSection attendance = data.attendance();
        if (!attendance.recorded()) {
            text.append("  No attendance recorded\n");
        } else {
            text.append("  Schedule: ").append(headerSafe(attendance.scheduleLabel())).append('\n')
                    .append("  First sign-in: ").append(headerSafe(attendance.firstSignIn())).append('\n')
                    .append("  Last sign-out: ").append(headerSafe(attendance.lastSignOut())).append('\n');
            if (!attendance.sessions().isEmpty()) {
                text.append("  Sessions:\n");
                for (String session : attendance.sessions()) {
                    text.append("    - ").append(headerSafe(session)).append('\n');
                }
            }
            text.append("  Total login time: ").append(headerSafe(attendance.loginTime())).append('\n')
                    .append("  Total break time: ").append(headerSafe(attendance.breakTime())).append('\n')
                    .append("  Net work time: ").append(headerSafe(attendance.netWorkTime())).append('\n')
                    .append("  Late by: ").append(headerSafe(attendance.lateBy())).append('\n')
                    .append("  Overtime: ").append(headerSafe(attendance.overtime())).append('\n');
        }
        text.append("\nWORK SUMMARY\n");
        if (data.items().isEmpty()) {
            text.append("  No items reported.\n");
        } else {
            for (WorkReportItemLine item : data.items()) {
                text.append("  - ").append(headerSafe(item.title()))
                        .append(" | ").append(headerSafe(nullToDash(item.project())))
                        .append(" | ").append(headerSafe(nullToDash(item.priority())))
                        .append(" | ").append(headerSafe(nullToDash(item.trackedTime())))
                        .append(" | ").append(headerSafe(item.status()));
                if (item.systemStatus() != null && !item.systemStatus().isBlank()) {
                    text.append(" (system: ").append(headerSafe(item.systemStatus())).append(')');
                }
                if (item.note() != null && !item.note().isBlank()) {
                    text.append(" | ").append(headerSafe(item.note()));
                }
                text.append('\n');
            }
        }
        int completed = count(data.items(), "COMPLETED");
        int inProgress = count(data.items(), "IN_PROGRESS");
        int notStarted = count(data.items(), "NOT_STARTED");
        int blocked = count(data.items(), "BLOCKED");
        text.append("  Totals: Completed ").append(completed)
                .append(", In progress ").append(inProgress)
                .append(", Not started ").append(notStarted)
                .append(", Blocked ").append(blocked)
                .append(", Total tracked time ").append(headerSafe(data.totalTrackedTime())).append('\n')
                .append("\nSUMMARY\n").append(data.summary()).append('\n')
                .append("\nTOMORROW'S PLAN / FOLLOW-UP\n")
                .append(data.tomorrowPlan() == null || data.tomorrowPlan().isBlank()
                        ? "None." : data.tomorrowPlan()).append("\n\n");
        text.append("BEGIN:AMS_WORK_REPORT\n")
                .append("AMS-REPORT-FORMAT: 2\n")
                .append("COMPANY:").append(machine(company)).append('\n')
                .append("EMPLOYEE_CODE:").append(machine(data.employeeCode())).append('\n')
                .append("REPORT_DATE:").append(dateText).append('\n')
                .append("SENT_AT:").append(machine(data.sentTime())).append('\n');
        if (!attendance.recorded()) {
            text.append("ATTENDANCE:No attendance recorded\n");
        } else {
            text.append("ATTENDANCE:schedule=").append(machine(attendance.scheduleLabel()))
                    .append("; login=").append(machine(attendance.loginTime()))
                    .append("; break=").append(machine(attendance.breakTime()))
                    .append("; net=").append(machine(attendance.netWorkTime()))
                    .append("; late=").append(machine(attendance.lateBy()))
                    .append("; overtime=").append(machine(attendance.overtime())).append('\n');
            for (String session : attendance.sessions()) {
                text.append("ATTENDANCE_SESSION:").append(machine(session)).append('\n');
            }
        }
        for (WorkReportItemLine item : data.items()) {
            text.append("ITEM:").append(machine(item.title()))
                    .append('|').append(machine(item.project()))
                    .append('|').append(machine(item.priority()))
                    .append('|').append(machine(item.trackedTime()))
                    .append('|').append(machine(item.status()))
                    .append('|').append(machine(item.systemStatus()))
                    .append('|').append(machine(item.note())).append('\n');
        }
        text.append("SUMMARY:").append(machine(data.summary())).append('\n')
                .append("TOMORROW_PLAN:").append(machine(data.tomorrowPlan())).append('\n')
                .append("END:AMS_WORK_REPORT\n\n")
                .append("This is an automated message from the AMS. Confidential - internal company use only.\n")
                .append("Do not reply or share this report. No passwords or secrets are included.");
        return text.toString();
    }

    private String buildWorkReportHtml(WorkReportEmailData data, String company,
                                       String dateText, String preheader) {
        WorkReportAttendanceSection attendance = data.attendance();
        int completed = count(data.items(), "COMPLETED");
        int inProgress = count(data.items(), "IN_PROGRESS");
        int notStarted = count(data.items(), "NOT_STARTED");
        int blocked = count(data.items(), "BLOCKED");

        StringBuilder html = new StringBuilder();
        html.append("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"/>")
                .append("<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"/>")
                .append("<title>Daily Work Report</title></head><body style=\"margin:0;padding:0;")
                .append(FONT_STACK).append(";color:").append(INK).append(";background-color:#f4f6f8;\">")
                .append("<div style=\"display:none;font-size:1px;line-height:1px;max-height:0;max-width:0;")
                .append("opacity:0;overflow:hidden;mso-hide:all\">")
                .append(escape(preheader)).append("&zwnj;&nbsp;</div>")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("border=\"0\" bgcolor=\"#f4f6f8\"><tr><td align=\"center\" style=\"padding:24px 12px\">")
                .append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("border=\"0\" bgcolor=\"#ffffff\" style=\"max-width:640px;border:1px solid ")
                .append(BORDER).append(";border-radius:8px;background-color:#ffffff;\">");

        // Header
        html.append("<tr><td bgcolor=\"#1e3a8a\" style=\"background-color:#1e3a8a;color:#ffffff;")
                .append("padding:22px 26px;\">")
                .append("<div style=\"font-size:11px;font-weight:700;letter-spacing:0.12em;")
                .append("text-transform:uppercase;color:#dbeafe;\">").append(escape(company)).append("</div>")
                .append("<div style=\"font-size:22px;font-weight:700;margin-top:6px;color:#ffffff;\">")
                .append("Daily Work Report</div>")
                .append("<div style=\"font-size:13px;color:#dbeafe;margin-top:8px;\">Report date: ")
                .append(escape(dateText)).append(" &nbsp;|&nbsp; Sent: ").append(escape(data.sentTime()))
                .append("</div></td></tr>");

        html.append(contentRow(sectionTitle("Employee")
                + infoTable(List.of(
                        "Name", nullToDash(data.employeeName()),
                        "Employee code", nullToDash(data.employeeCode()),
                        "Department", nullToDash(data.department()),
                        "Designation", nullToDash(data.designation()),
                        "Email", nullToDash(data.employeeEmail())))));

        StringBuilder attendanceBody = new StringBuilder();
        if (!attendance.recorded()) {
            attendanceBody.append("<p style=\"margin:0;color:").append(MUTED)
                    .append(";font-size:14px;\">No attendance recorded</p>");
        } else {
            attendanceBody.append(infoTable(List.of(
                    "Schedule", nullToDash(attendance.scheduleLabel()),
                    "First sign-in", nullToDash(attendance.firstSignIn()),
                    "Last sign-out", nullToDash(attendance.lastSignOut()),
                    "Total login time", nullToDash(attendance.loginTime()),
                    "Total break time", nullToDash(attendance.breakTime()),
                    "Net work time", nullToDash(attendance.netWorkTime()),
                    "Late by", nullToDash(attendance.lateBy()),
                    "Overtime", nullToDash(attendance.overtime()))));
            if (!attendance.sessions().isEmpty()) {
                attendanceBody.append("<p style=\"margin:14px 0 6px;font-size:12px;font-weight:700;")
                        .append("color:").append(MUTED).append(";\">Sessions</p><ul style=\"margin:0;")
                        .append("padding-left:18px;font-size:13px;color:").append(INK).append(";\">");
                for (String session : attendance.sessions()) {
                    attendanceBody.append("<li>").append(escape(session)).append("</li>");
                }
                attendanceBody.append("</ul>");
            }
        }
        html.append(contentRow(sectionTitle("Attendance") + attendanceBody));

        StringBuilder workBody = new StringBuilder();
        workBody.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" ")
                .append("border=\"0\" style=\"border-collapse:collapse;font-size:13px;\">")
                .append("<tr style=\"background-color:#f1f5f9;\">")
                .append(th("Task")).append(th("Project")).append(th("Priority"))
                .append(th("Tracked time")).append(th("Status")).append(th("Note")).append("</tr>");
        if (data.items().isEmpty()) {
            workBody.append("<tr><td colspan=\"6\" style=\"padding:14px 10px;color:")
                    .append(MUTED).append(";\">No items reported.</td></tr>");
        } else {
            for (WorkReportItemLine item : data.items()) {
                workBody.append("<tr>")
                        .append(td(escape(nullToDash(item.title()))))
                        .append(td(escape(nullToDash(item.project()))))
                        .append(td(escape(nullToDash(item.priority()))))
                        .append(td(escape(nullToDash(item.trackedTime()))))
                        .append(td(statusPill(item.status(), item.systemStatus())))
                        .append(td(escape(nullToDash(item.note()))))
                        .append("</tr>");
            }
        }
        workBody.append("</table>")
                .append("<p style=\"margin:14px 0 0;font-size:12px;color:").append(MUTED).append(";\">")
                .append("Completed: <strong>").append(completed).append("</strong> &nbsp;|&nbsp; ")
                .append("In progress: <strong>").append(inProgress).append("</strong> &nbsp;|&nbsp; ")
                .append("Not started: <strong>").append(notStarted).append("</strong> &nbsp;|&nbsp; ")
                .append("Blocked: <strong>").append(blocked).append("</strong> &nbsp;|&nbsp; ")
                .append("Total tracked time: <strong>").append(escape(data.totalTrackedTime()))
                .append("</strong></p>");
        html.append(contentRow(sectionTitle("Work summary") + workBody));

        html.append(contentRow(sectionTitle("Summary") + box(data.summary())));
        html.append(contentRow(sectionTitle("Tomorrow's plan / follow-up")
                + box(data.tomorrowPlan() == null || data.tomorrowPlan().isBlank()
                        ? "None." : data.tomorrowPlan())));
        html.append("<tr><td style=\"padding:18px 26px;background-color:#f8fafc;border-top:1px solid ")
                .append(BORDER).append(";font-size:11px;line-height:18px;color:").append(MUTED).append(";\">")
                .append("This is an automated message from the AMS. Confidential - for internal company use only. ")
                .append("Do not reply or share this report. No passwords or secrets are included.")
                .append("</td></tr>");
        html.append("</table></td></tr></table></body></html>");
        return html.toString();
    }

    private String contentRow(String body) {
        return "<tr><td style=\"padding:20px 26px;border-bottom:1px solid " + BORDER + ";\">"
                + body + "</td></tr>";
    }

    private String sectionTitle(String title) {
        return "<div style=\"font-size:12px;font-weight:700;letter-spacing:0.08em;text-transform:uppercase;color:"
                + ACCENT + ";margin:0 0 12px;\">" + escape(title) + "</div>";
    }

    private String infoTable(List<String> pairs) {
        StringBuilder table = new StringBuilder("<table role=\"presentation\" width=\"100%\" "
                + "cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"font-size:13px;\">");
        for (int i = 0; i < pairs.size(); i += 2) {
            table.append("<tr><td style=\"padding:5px 10px 5px 0;width:34%;color:")
                    .append(MUTED).append(";vertical-align:top;\">").append(escape(pairs.get(i)))
                    .append("</td><td style=\"padding:5px 0;color:").append(INK)
                    .append(";vertical-align:top;font-weight:600;\">")
                    .append(escape(pairs.get(i + 1))).append("</td></tr>");
        }
        return table.append("</table>").toString();
    }

    private String th(String label) {
        return "<th align=\"left\" style=\"padding:9px 10px;font-size:11px;font-weight:700;color:"
                + MUTED + ";text-transform:uppercase;letter-spacing:0.05em;border-bottom:1px solid "
                + BORDER + ";\">" + escape(label) + "</th>";
    }

    private String td(String value) {
        return "<td style=\"padding:10px;border-bottom:1px solid #eef2f6;vertical-align:top;\">"
                + value + "</td>";
    }

    private String statusPill(String status, String systemStatus) {
        String bg = "#f8fafc";
        String fg = "#334155";
        String border = "#cbd5e1";
        if ("COMPLETED".equals(status)) {
            bg = "#ecfdf5"; fg = "#065f46"; border = "#a7f3d0";
        } else if ("IN_PROGRESS".equals(status)) {
            bg = "#eff6ff"; fg = "#1e40af"; border = "#bfdbfe";
        } else if ("BLOCKED".equals(status)) {
            bg = "#fef2f2"; fg = "#991b1b"; border = "#fecaca";
        }
        String label = switch (status == null ? "" : status) {
            case "COMPLETED" -> "Completed";
            case "IN_PROGRESS" -> "In progress";
            case "BLOCKED" -> "Blocked";
            case "NOT_STARTED" -> "Not started";
            default -> "Not started";
        };
        StringBuilder pill = new StringBuilder("<span style=\"display:inline-block;padding:3px 9px;")
                .append("border-radius:999px;font-size:11px;font-weight:700;white-space:nowrap;")
                .append("background-color:").append(bg).append(";color:").append(fg)
                .append(";border:1px solid ").append(border).append(";\">")
                .append(label).append("</span>");
        if (systemStatus != null && !systemStatus.isBlank()) {
            pill.append("<div style=\"margin-top:4px;font-size:11px;color:").append(MUTED)
                    .append(";\">System: ").append(escape(systemStatus)).append("</div>");
        }
        return pill.toString();
    }

    private String box(String text) {
        String value = text == null || text.isBlank() ? "None." : text;
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "bgcolor=\"#f8fafc\" style=\"background-color:#f8fafc;border-left:3px solid " + ACCENT + ";\">"
                + "<tr><td style=\"padding:12px 14px;font-size:13px;line-height:20px;color:" + INK + ";\">"
                + escape(value).replace("\r\n", "\n").replace("\n", "<br/>")
                + "</td></tr></table>";
    }

    private int count(List<WorkReportItemLine> items, String status) {
        return (int) items.stream().filter(item -> status.equals(item.status())).count();
    }

    private String nullToDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    /** Neutralizes CR/LF and other control characters to prevent header injection. */
    private String headerSafe(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder safe = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            safe.append(c < 0x20 || c == 0x7F ? ' ' : c);
        }
        return safe.toString().trim();
    }

    /** Keeps one-label-per-line, pipe-delimited machine block safe from delimiter injection. */
    private String machine(String value) {
        if (value == null) {
            return "";
        }
        return headerSafe(value).replace('|', ' ').trim();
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
