package com.likers.ams.settings.api;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record BusinessSettingUpdateRequest(
        @NotNull JsonNode value,
        @Size(max = 1000) String reason
) {
}
