package com.likers.ams.attendance;

public class AttendanceReviewNotFoundException extends RuntimeException {
    public AttendanceReviewNotFoundException(Long id) {
        super("Attendance review record " + id + " was not found.");
    }
}
