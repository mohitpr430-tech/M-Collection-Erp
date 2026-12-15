package com.mcollection.erp.shared.api;

import java.time.Instant;
import java.util.List;

/** Standard error response body for every non-2xx API response. */
public record ApiError(
        int status,
        String code,
        String message,
        String path,
        String correlationId,
        Instant timestamp,
        List<FieldIssue> fieldIssues
) {
    public record FieldIssue(String field, String message) {}

    public static ApiError of(int status, String code, String message, String path, String correlationId) {
        return new ApiError(status, code, message, path, correlationId, Instant.now(), null);
    }
}
