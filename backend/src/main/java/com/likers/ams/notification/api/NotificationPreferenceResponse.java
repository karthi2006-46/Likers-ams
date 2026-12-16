package com.likers.ams.notification.api;

import com.likers.ams.notification.NotificationChannel;

public record NotificationPreferenceResponse(
        String category,
        NotificationChannel channel,
        boolean enabled,
        boolean critical
) {
}
