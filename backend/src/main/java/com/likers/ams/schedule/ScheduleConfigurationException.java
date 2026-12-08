package com.likers.ams.schedule;

public class ScheduleConfigurationException extends RuntimeException {
    public ScheduleConfigurationException(String message) {
        super(message);
    }

    public ScheduleConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
