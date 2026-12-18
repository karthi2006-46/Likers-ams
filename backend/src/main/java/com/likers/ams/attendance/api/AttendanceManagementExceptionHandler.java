package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceConfigurationException;
import com.likers.ams.attendance.AttendanceConflictException;
import com.likers.ams.attendance.AttendanceHistoryValidationException;
import com.likers.ams.attendance.AttendanceReviewNotFoundException;
import com.likers.ams.employee.EmployeeNotFoundException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {AttendanceController.class, AdminAttendanceController.class})
public class AttendanceManagementExceptionHandler {
    @ExceptionHandler(AttendanceHistoryValidationException.class)
    public ResponseEntity<AttendanceError> handleHistoryValidation(
            AttendanceHistoryValidationException exception
    ) {
        return ResponseEntity.badRequest()
                .body(new AttendanceError("INVALID_ATTENDANCE_HISTORY_RANGE", exception.getMessage()));
    }

    @ExceptionHandler(AttendanceConflictException.class)
    public ResponseEntity<AttendanceError> handleConflict(AttendanceConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new AttendanceError("ATTENDANCE_CONFLICT", exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<AttendanceError> handleDataConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new AttendanceError("ATTENDANCE_CONFLICT", "Attendance conflicts with an existing record."));
    }

    @ExceptionHandler(EmployeeNotFoundException.class)
    public ResponseEntity<AttendanceError> handleNotFound(EmployeeNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new AttendanceError("EMPLOYEE_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(AttendanceReviewNotFoundException.class)
    public ResponseEntity<AttendanceError> handleReviewNotFound(AttendanceReviewNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new AttendanceError("ATTENDANCE_REVIEW_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(AttendanceConfigurationException.class)
    public ResponseEntity<AttendanceError> handleConfiguration(AttendanceConfigurationException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new AttendanceError("ATTENDANCE_CONFIGURATION_REQUIRED", exception.getMessage()));
    }
}
