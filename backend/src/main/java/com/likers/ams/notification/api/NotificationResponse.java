package com.likers.ams.notification.api;

import java.time.LocalDateTime;

public record NotificationResponse(
        Long id,
        String category,
        String title,
        String message,
        LocalDateTime createdAtUtc,
        LocalDateTime readAtUtc
) {
}
