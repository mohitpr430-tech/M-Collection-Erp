package com.mcollection.erp.shared.api;

import org.springframework.http.HttpStatus;

/**
 * API exception hierarchy — controllers and services throw these;
 * GlobalExceptionHandler maps them to standard ApiError responses.
 * Internal stack traces are never exposed to clients.
 */
public class ApiExceptions {

    public static class NotFoundException extends ApiException {
        public NotFoundException(String message) { super(HttpStatus.NOT_FOUND, "NOT_FOUND", message); }
    }

    public static class BadRequestException extends ApiException {
        public BadRequestException(String message) { super(HttpStatus.BAD_REQUEST, "BAD_REQUEST", message); }
    }

    public static class ConflictException extends ApiException {
        public ConflictException(String message) { super(HttpStatus.CONFLICT, "CONFLICT", message); }
    }

    public static class ValidationException extends ApiException {
        public ValidationException(String message) { super(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", message); }
    }

    public static class ForbiddenException extends ApiException {
        public ForbiddenException(String message) { super(HttpStatus.FORBIDDEN, "FORBIDDEN", message); }
    }

    public static class UnauthorizedException extends ApiException {
        public UnauthorizedException(String message) { super(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message); }
    }

    public static class TooManyRequestsException extends ApiException {
        public TooManyRequestsException(String message) { super(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", message); }
    }

    public static class ApiException extends RuntimeException {
        private final HttpStatus status;
        private final String code;

        public ApiException(HttpStatus status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }

        public HttpStatus status() { return status; }
        public String code() { return code; }
    }
}
