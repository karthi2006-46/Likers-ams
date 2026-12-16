package com.likers.ams.settings.api;

import com.likers.ams.settings.BusinessPolicyVersion;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record BusinessSettingHistoryResponse(
        Long id,
        String versionLabel,
        String value,
        LocalDate effectiveFrom,
        Long createdBy,
        LocalDateTime createdAtUtc
) {
    public static BusinessSettingHistoryResponse from(BusinessPolicyVersion version) {
        return new BusinessSettingHistoryResponse(
                version.getId(),
                version.getVersionLabel(),
                version.getPolicyValues(),
                version.getEffectiveFrom(),
                version.getCreatedBy().getId(),
                version.getCreatedAtUtc()
        );
    }
}
