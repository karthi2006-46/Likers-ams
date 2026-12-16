package com.likers.ams.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The single error response contract for the API.
 * {@code details} is omitted when there is nothing to add.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(
        String code,
        String message,
        List<String> details,
        String traceId
) {
    public static ApiError of(String code, String message, String traceId) {
        return new ApiError(code, message, null, traceId);
    }
}
