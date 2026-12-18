package com.likers.ams.settings;

/**
 * Business Settings keys for every pending policy decision (Policy 4.10).
 * Unset means "not configured": dependent features must stay safe.
 */
public enum SettingsKey {
    MISSING_SIGN_OUT_CUTOFF_MINUTES("Minutes past shift end before an open session is INCOMPLETE"),
    MISSING_SIGN_OUT_REMINDER_MINUTES("Reminder interval for a missing sign-out"),
    UNFINISHED_BREAK_REMINDER_MINUTES("Reminder interval for an unfinished break"),
    OVERTIME_ROUNDING("Rounding rule for overtime"),
    OVERTIME_COMPENSATION("Overtime compensation / pay treatment"),
    OVERTIME_ON_HOLIDAY("Overtime treatment on holiday or weekly-off days"),
    EARLY_DEPARTURE_RULES("Early-departure rules"),
    HALF_DAY_LEAVE_HANDLING("How half-day leave reduces required hours"),
    SESSION_ABSOLUTE_TIMEOUT(
            "Session absolute timeout",
            "Property-driven, restart required: set ams.security.session.absolute-timeout "
                    + "(AMS_SESSION_ABSOLUTE_TIMEOUT) and restart. This setting does not change a running session."),
    WORK_REPORT_LOCK_TIME("Daily work report lock time (HH:mm, company timezone)"),
    WORK_REPORT_REMINDER_TIME("Daily work report reminder time (HH:mm, company timezone)"),
    WORK_REPORT_DIGEST_TIME("Daily admin work report digest time (HH:mm, company timezone)"),
    PERFORMANCE_SCORE("Composite performance score definition");

    private final String description;
    private final String activation;

    SettingsKey(String description) {
        this(description, "Live: read at run time by the dependent feature");
    }

    SettingsKey(String description, String activation) {
        this.description = description;
        this.activation = activation;
    }

    public String description() {
        return description;
    }

    /** How a stored value takes effect, shown in the admin API. */
    public String activation() {
        return activation;
    }

    public boolean requiresNonNegativeInteger() {
        return this == MISSING_SIGN_OUT_CUTOFF_MINUTES
                || this == MISSING_SIGN_OUT_REMINDER_MINUTES
                || this == UNFINISHED_BREAK_REMINDER_MINUTES;
    }

    public boolean requiresLocalTime() {
        return this == WORK_REPORT_LOCK_TIME
                || this == WORK_REPORT_REMINDER_TIME
                || this == WORK_REPORT_DIGEST_TIME;
    }
}
