package com.likers.ams.schedule;

public class ScheduleNotFoundException extends RuntimeException {
    public ScheduleNotFoundException(Long id) {
        super("Schedule " + id + " was not found.");
    }
}
