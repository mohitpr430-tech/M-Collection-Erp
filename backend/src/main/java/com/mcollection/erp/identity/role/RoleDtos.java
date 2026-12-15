package com.mcollection.erp.identity.role;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Set;

public final class RoleDtos {
    private RoleDtos() {}

    public record CreateRoleRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 80) String name,
            @Size(max = 300) String description,
            Set<String> permissions) {}

    public record UpdateRoleRequest(
            @NotBlank @Size(max = 80) String name,
            @Size(max = 300) String description,
            Set<String> permissions) {}

    public record PermissionView(String code, String module, String description) {}

    public record RoleView(
            String id, String code, String name, String description, boolean system,
            Set<String> permissions, long version) {}

    public record PermissionMatrixEntry(String role, String code, boolean granted) {}
}
