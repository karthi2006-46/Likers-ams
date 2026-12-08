package com.likers.ams.holiday;

public class HolidayNotFoundException extends RuntimeException {
    public HolidayNotFoundException(Long id) {
        super("Holiday " + id + " was not found.");
    }
}
