package com.likers.ams.settings;

import java.time.LocalTime;
import java.util.Optional;

/**
 * Business Settings read port. Values are company policy configured by the
 * owner; unset means "not configured" and dependent features must behave safely.
 */
public interface BusinessSettings {
    /** Minutes after shift end (or clock-in) before an open session is INCOMPLETE. */
    Optional<Integer> missingSignOutCutoffMinutes();

    /** HH:mm company-local lock time for the daily work report. */
    Optional<LocalTime> workReportLockTime();

    /** HH:mm company-local reminder time for the daily work report. */
    Optional<LocalTime> workReportReminderTime();

    /** HH:mm company-local time for the daily admin work report digest. */
    Optional<LocalTime> workReportDigestTime();
}
