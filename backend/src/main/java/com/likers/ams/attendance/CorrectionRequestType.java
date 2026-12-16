package com.likers.ams.attendance;

/** Policy 4.9 correction request types. */
public enum CorrectionRequestType {
    MISSING_CLOCK_IN,
    MISSING_CLOCK_OUT,
    INCORRECT_CLOCK_IN,
    INCORRECT_CLOCK_OUT,
    INCORRECT_BREAK_START,
    INCORRECT_BREAK_END,
    INCORRECT_ATTENDANCE_DATE
}
