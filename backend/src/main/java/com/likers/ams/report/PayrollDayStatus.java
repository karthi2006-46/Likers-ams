package com.likers.ams.report;

/** Day status used by payroll reports (independent of legacy attendance statuses). */
public enum PayrollDayStatus {
    PRESENT,
    ABSENT,
    LEAVE,
    HOLIDAY,
    WEEKLY_OFF,
    INCOMPLETE
}
