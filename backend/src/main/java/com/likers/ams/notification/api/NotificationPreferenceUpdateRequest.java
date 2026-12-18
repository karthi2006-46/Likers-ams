package com.likers.ams.notification.api;

import com.likers.ams.notification.NotificationChannel;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record NotificationPreferenceUpdateRequest(
        @NotBlank @Size(max = 40) String category,
        @NotNull NotificationChannel channel,
        boolean enabled
) {
}
