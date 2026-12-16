package com.likers.ams.common.api;

import com.likers.ams.attendance.AttendanceConfigurationException;
import com.likers.ams.attendance.AttendanceConflictException;
import com.likers.ams.attendance.AttendanceHistoryValidationException;
import com.likers.ams.attendance.AttendanceReviewNotFoundException;
import com.likers.ams.attendance.AttendanceValidationException;
import com.likers.ams.auth.PasswordPolicyViolationException;
import com.likers.ams.employee.EmployeeConflictException;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.holiday.HolidayNotFoundException;
import com.likers.ams.holiday.HolidayValidationException;
import com.likers.ams.leave.LeaveConflictException;
import com.likers.ams.leave.LeaveNotFoundException;
import com.likers.ams.leave.LeaveValidationException;
import com.likers.ams.notification.NotificationNotFoundException;
import com.likers.ams.notification.NotificationPreferenceException;
import com.likers.ams.report.ReportRangeException;
import com.likers.ams.schedule.ScheduleAssignmentNotFoundException;
import com.likers.ams.schedule.ScheduleConfigurationException;
import com.likers.ams.schedule.ScheduleConflictException;
import com.likers.ams.schedule.ScheduleNotFoundException;
import com.likers.ams.schedule.ScheduleValidationException;
import com.likers.ams.settings.SettingsValidationException;
import com.likers.ams.task.TaskConflictException;
import com.likers.ams.task.TaskNotFoundException;
import com.likers.ams.task.TaskValidationException;
import com.likers.ams.workreport.WorkReportConflictException;
import com.likers.ams.workreport.WorkReportValidationException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/**
 * Single API-wide exception handler. Every error response uses {@link ApiError}
 * ({@code code, message, details?, traceId}); internals such as stack traces or
 * SQL are never returned to clients.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // --- Domain errors -----------------------------------------------------

    @ExceptionHandler(EmployeeNotFoundException.class)
    public ResponseEntity<ApiError> handleEmployeeNotFound(EmployeeNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "EMPLOYEE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(EmployeeConflictException.class)
    public ResponseEntity<ApiError> handleEmployeeConflict(EmployeeConflictException exception) {
        return response(HttpStatus.CONFLICT, "EMPLOYEE_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(PasswordPolicyViolationException.class)
    public ResponseEntity<ApiError> handlePasswordPolicy(PasswordPolicyViolationException exception) {
        return response(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY_VIOLATION", exception.getMessage());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ApiError> handleAuthenticationFailure(AuthenticationException exception) {
        return response(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_FAILED", "Invalid login ID or password.");
    }

    @ExceptionHandler(AttendanceConflictException.class)
    public ResponseEntity<ApiError> handleAttendanceConflict(AttendanceConflictException exception) {
        return response(HttpStatus.CONFLICT, "ATTENDANCE_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(AttendanceConfigurationException.class)
    public ResponseEntity<ApiError> handleAttendanceConfiguration(AttendanceConfigurationException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "ATTENDANCE_CONFIGURATION_REQUIRED", exception.getMessage());
    }

    @ExceptionHandler(AttendanceHistoryValidationException.class)
    public ResponseEntity<ApiError> handleAttendanceHistory(AttendanceHistoryValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_ATTENDANCE_HISTORY_RANGE", exception.getMessage());
    }

    @ExceptionHandler(AttendanceReviewNotFoundException.class)
    public ResponseEntity<ApiError> handleAttendanceReviewNotFound(AttendanceReviewNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "ATTENDANCE_REVIEW_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(AttendanceValidationException.class)
    public ResponseEntity<ApiError> handleAttendanceValidation(AttendanceValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "ATTENDANCE_VALIDATION", exception.getMessage());
    }

    @ExceptionHandler({ScheduleNotFoundException.class, ScheduleAssignmentNotFoundException.class})
    public ResponseEntity<ApiError> handleScheduleNotFound(RuntimeException exception) {
        return response(HttpStatus.NOT_FOUND, "SCHEDULE_RESOURCE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(ScheduleConflictException.class)
    public ResponseEntity<ApiError> handleScheduleConflict(ScheduleConflictException exception) {
        return response(HttpStatus.CONFLICT, "SCHEDULE_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(ScheduleConfigurationException.class)
    public ResponseEntity<ApiError> handleScheduleConfiguration(ScheduleConfigurationException exception) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "SCHEDULE_CONFIGURATION_REQUIRED", exception.getMessage());
    }

    @ExceptionHandler(ScheduleValidationException.class)
    public ResponseEntity<ApiError> handleScheduleValidation(ScheduleValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", exception.getMessage());
    }

    @ExceptionHandler(LeaveConflictException.class)
    public ResponseEntity<ApiError> handleLeaveConflict(LeaveConflictException exception) {
        return response(HttpStatus.CONFLICT, "LEAVE_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(LeaveNotFoundException.class)
    public ResponseEntity<ApiError> handleLeaveNotFound(LeaveNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "LEAVE_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(LeaveValidationException.class)
    public ResponseEntity<ApiError> handleLeaveValidation(LeaveValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "LEAVE_VALIDATION", exception.getMessage());
    }

    @ExceptionHandler(TaskConflictException.class)
    public ResponseEntity<ApiError> handleTaskConflict(TaskConflictException exception) {
        return response(HttpStatus.CONFLICT, "TASK_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(TaskNotFoundException.class)
    public ResponseEntity<ApiError> handleTaskNotFound(TaskNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "TASK_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(TaskValidationException.class)
    public ResponseEntity<ApiError> handleTaskValidation(TaskValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "TASK_VALIDATION", exception.getMessage());
    }

    @ExceptionHandler(WorkReportConflictException.class)
    public ResponseEntity<ApiError> handleWorkReportConflict(WorkReportConflictException exception) {
        return response(HttpStatus.CONFLICT, "WORK_REPORT_CONFLICT", exception.getMessage());
    }

    @ExceptionHandler(WorkReportValidationException.class)
    public ResponseEntity<ApiError> handleWorkReportValidation(WorkReportValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "WORK_REPORT_VALIDATION", exception.getMessage());
    }

    @ExceptionHandler(NotificationNotFoundException.class)
    public ResponseEntity<ApiError> handleNotificationNotFound(NotificationNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(NotificationPreferenceException.class)
    public ResponseEntity<ApiError> handleNotificationPreference(NotificationPreferenceException exception) {
        return response(HttpStatus.BAD_REQUEST, "NOTIFICATION_PREFERENCE", exception.getMessage());
    }

    @ExceptionHandler(HolidayNotFoundException.class)
    public ResponseEntity<ApiError> handleHolidayNotFound(HolidayNotFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "HOLIDAY_NOT_FOUND", exception.getMessage());
    }

    @ExceptionHandler(HolidayValidationException.class)
    public ResponseEntity<ApiError> handleHolidayValidation(HolidayValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", exception.getMessage());
    }

    @ExceptionHandler(SettingsValidationException.class)
    public ResponseEntity<ApiError> handleSettingsValidation(SettingsValidationException exception) {
        return response(HttpStatus.BAD_REQUEST, "SETTINGS_VALIDATION", exception.getMessage());
    }

    @ExceptionHandler(ReportRangeException.class)
    public ResponseEntity<ApiError> handleReportRange(ReportRangeException exception) {
        return response(HttpStatus.BAD_REQUEST, "REPORT_RANGE_INVALID", exception.getMessage());
    }

    // --- Request / framework errors ---------------------------------------

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleInvalidBody(MethodArgumentNotValidException exception) {
        List<String> details = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": "
                        + (error.getDefaultMessage() == null ? "invalid" : error.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest().body(new ApiError(
                "VALIDATION_FAILED",
                "Request validation failed.",
                details.isEmpty() ? null : details,
                traceId()
        ));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ApiError> handleMethodValidation(HandlerMethodValidationException exception) {
        List<String> details = exception.getAllErrors().stream()
                .map(error -> error.getDefaultMessage() == null ? "invalid" : error.getDefaultMessage())
                .toList();
        return ResponseEntity.badRequest().body(new ApiError(
                "VALIDATION_FAILED",
                "Request validation failed.",
                details.isEmpty() ? null : details,
                traceId()
        ));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiError> handleConstraintViolation(ConstraintViolationException exception) {
        List<String> details = exception.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
                .toList();
        return ResponseEntity.badRequest().body(new ApiError(
                "VALIDATION_FAILED",
                "Request validation failed.",
                details.isEmpty() ? null : details,
                traceId()
        ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException exception) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST_BODY", "The request body is missing or malformed.");
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiError> handleInvalidParameter(Exception exception) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "A request parameter is missing or invalid.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiError> handleAccessDenied(AccessDeniedException exception) {
        return response(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied.");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiError> handleDataIntegrity(DataIntegrityViolationException exception) {
        log.warn("Data integrity violation [traceId={}]", traceId(), exception);
        return response(HttpStatus.CONFLICT, "DATA_CONFLICT", "The request conflicts with existing data.");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiError> handleOptimisticLock(OptimisticLockingFailureException exception) {
        return response(HttpStatus.CONFLICT, "CONCURRENT_UPDATE", "The record changed in another request. Reload and try again.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiError> handleResponseStatus(ResponseStatusException exception) {
        HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
        HttpStatus resolved = status == null ? HttpStatus.BAD_REQUEST : status;
        String message = exception.getReason() == null ? resolved.getReasonPhrase() : exception.getReason();
        return response(resolved, "REQUEST_REJECTED", message);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResource(NoResourceFoundException exception) {
        return response(HttpStatus.NOT_FOUND, "NOT_FOUND", "The requested resource does not exist.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException exception) {
        return response(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED", "This HTTP method is not supported here.");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception exception) {
        String traceId = traceId();
        log.error("Unhandled exception [traceId={}]", traceId, exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiError.of(
                "INTERNAL_ERROR",
                "An unexpected error occurred. Quote the trace id when reporting it.",
                traceId
        ));
    }

    private ResponseEntity<ApiError> response(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(ApiError.of(code, message, traceId()));
    }

    private String traceId() {
        return MDC.get("traceId");
    }
}
