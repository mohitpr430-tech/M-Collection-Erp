package com.mcollection.erp.identity.user;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.Set;

/** User management DTOs. Password hashes never leave the service layer. */
public final class UserDtos {
    private UserDtos() {}

    public record CreateUserRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 10, max = 128) String password,
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 24) String phone,
            @Schema(description = "Role codes to assign") Set<String> roles,
            Boolean mustChangePassword) {
        public CreateUserRequest {
            if (mustChangePassword == null) mustChangePassword = false; // Jackson 3: absent primitive → null
            if (roles == null) roles = java.util.Set.of();
        }
    }

    public record UpdateUserRequest(
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 24) String phone,
            Set<String> roles) {}

    public record AdminResetPasswordRequest(@NotBlank @Size(min = 10, max = 128) String newPassword) {}

    public record StatusRequest(boolean active) {}

    public record UserView(
            String id,
            String email,
            String fullName,
            String phone,
            boolean active,
            boolean superAdmin,
            boolean mustChangePassword,
            Set<String> roles,
            OffsetDateTime lastLoginAt,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            long version) {}

    public record UserListFilters(String q, Boolean active) {}
}
