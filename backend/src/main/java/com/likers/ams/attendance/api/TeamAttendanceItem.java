package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceResponse;

public record TeamAttendanceItem(
        Long employeeId,
        String employeeCode,
        String employeeName,
        String department,
        String designation,
        AttendanceResponse attendance
) {
}
