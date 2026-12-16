package com.likers.ams.attendance;

/**
 * Calendar classification of a workday for one employee.
 * LEAVE: no clock-in is allowed (Policy 4.1).
 * HOLIDAY / WEEKLY_OFF: the employee may work, and the day is recorded separately.
 */
public enum AttendanceDayType {
    WORKING_DAY,
    LEAVE,
    HOLIDAY,
    WEEKLY_OFF
}
