package com.likers.ams.holiday.api;

import com.likers.ams.holiday.HolidayNotFoundException;
import com.likers.ams.holiday.HolidayValidationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = HolidayController.class)
public class HolidayManagementExceptionHandler {
    @ExceptionHandler(HolidayNotFoundException.class)
    public ResponseEntity<HolidayError> handleNotFound(HolidayNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new HolidayError("HOLIDAY_NOT_FOUND", exception.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<HolidayError> handleConflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new HolidayError("HOLIDAY_CONFLICT", "The holiday conflicts with existing data."));
    }

    @ExceptionHandler({HolidayValidationException.class, MethodArgumentNotValidException.class})
    public ResponseEntity<HolidayError> handleInvalidRequest(Exception exception) {
        String message = exception instanceof HolidayValidationException
                ? exception.getMessage()
                : "Check the holiday fields and try again.";
        return ResponseEntity.badRequest().body(new HolidayError("VALIDATION_FAILED", message));
    }
}
