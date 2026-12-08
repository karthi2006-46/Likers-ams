package com.likers.ams.attendance;

public class AttendanceConfigurationException extends RuntimeException {
    public AttendanceConfigurationException(String message) {
        super(message);
    }

    public AttendanceConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
