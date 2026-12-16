package com.likers.ams.settings.api;

import com.likers.ams.settings.ApplicationSetting;
import com.likers.ams.settings.SettingsKey;

import java.time.LocalDateTime;

public record BusinessSettingResponse(
        String key,
        String description,
        String activation,
        String value,
        Long updatedBy,
        LocalDateTime updatedAtUtc
) {
    public static BusinessSettingResponse from(SettingsKey key, ApplicationSetting setting) {
        return new BusinessSettingResponse(
                key.name(),
                key.description(),
                key.activation(),
                setting == null ? null : setting.getSettingValue(),
                setting == null || setting.getUpdatedBy() == null ? null : setting.getUpdatedBy().getId(),
                setting == null ? null : setting.getUpdatedAtUtc()
        );
    }
}
