package com.likers.ams.attendance;

/**
 * Day totals computed by {@link AttendanceCalculationService}. This is the only
 * place attendance formulas live: dashboards, reports and responses reuse it.
 *
 * @param loginSeconds        sum of the day's session durations
 * @param breakSeconds        sum of all break durations (including excess)
 * @param netWorkSeconds      login minus break, never negative
 * @param requiredNetSeconds  net work required for the day (schedule or policy default)
 * @param breakAllowanceSeconds daily break allowance (schedule or policy default)
 * @param shortfallSeconds    max(0, required net - net work)
 * @param overtimeSeconds     max(0, net work - overtime threshold)
 * @param late                true only for a fixed shift and only beyond start + grace
 * @param lateMinutes         minutes from shift start (not from the end of grace)
 */
public record AttendanceMetrics(
        long loginSeconds,
        long breakSeconds,
        long netWorkSeconds,
        long requiredNetSeconds,
        long breakAllowanceSeconds,
        long shortfallSeconds,
        long overtimeSeconds,
        boolean late,
        long lateMinutes,
        AttendanceTone netWorkTone,
        AttendanceTone breakTone,
        AttendanceTone lateTone,
        AttendanceTone shortfallTone,
        AttendanceTone overtimeTone,
        String lateLabel,
        String netWorkLabel,
        String breakLabel,
        String shortfallLabel,
        String overtimeLabel,
        boolean scheduleMissing
) {
}
