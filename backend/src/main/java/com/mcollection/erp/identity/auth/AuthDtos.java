package com.mcollection.erp.identity.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.Set;

/** Request/response DTOs for authentication and self-service profile. */
public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(
            @Schema(example = "admin@mcollection.in")
            @NotBlank @Email String email,
            @NotBlank String password,
            Boolean rememberMe) {
        public LoginRequest {
            if (rememberMe == null) rememberMe = false; // Jackson 3: absent primitive → null
        }
    }

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 10, max = 128) String newPassword) {}

    public record ChangePasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 10, max = 128) String newPassword) {}

    public record UpdateProfileRequest(@NotBlank @Size(max = 120) String fullName, @Size(max = 24) String phone) {}

    public record SessionUser(
            String id,
            String email,
            String fullName,
            boolean mustChangePassword,
            Set<String> roles,
            Set<String> permissions) {}

    public record LoginResponse(String token, OffsetDateTime expiresAt, SessionUser user) {}

    public record MeResponse(String id, String email, String fullName, String phone,
                             boolean mustChangePassword, boolean superAdmin,
                             Set<String> roles, Set<String> permissions) {}

    public record MessageResponse(String message) {}
}
