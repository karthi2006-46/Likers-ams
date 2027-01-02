package com.likers.ams.attendance;

import jakarta.persistence.Column;

import java.lang.reflect.Field;

/** Test-only inspection of legacy database columns that application code must never set. */
final class ReviewFlagInspection {
    private ReviewFlagInspection() {
    }

    static boolean isFlagged(AttendanceSession session) {
        return Boolean.TRUE.equals(fieldByColumn(session, "needs_review"));
    }

    static boolean hasReason(AttendanceSession session) {
        return fieldByColumn(session, "review_reason") != null;
    }

    private static Object fieldByColumn(AttendanceSession session, String columnName) {
        for (Field field : AttendanceSession.class.getDeclaredFields()) {
            Column column = field.getAnnotation(Column.class);
            if (column != null && columnName.equals(column.name())) {
                try {
                    field.setAccessible(true);
                    return field.get(session);
                } catch (IllegalAccessException exception) {
                    throw new AssertionError(exception);
                }
            }
        }
        throw new AssertionError("Column not mapped: " + columnName);
    }
}
