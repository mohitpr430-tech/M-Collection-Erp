package com.mcollection.erp.identity.security;

import com.mcollection.erp.identity.role.Role;
import com.mcollection.erp.identity.user.User;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Immutable authenticated principal carried in the SecurityContext.
 * Roles are exposed as ROLE_* authorities, permissions as raw codes.
 */
public record AppUserPrincipal(
        UUID userId,
        UUID sessionId,
        UUID companyId,
        String email,
        String fullName,
        boolean superAdmin,
        Set<String> roles,
        Set<String> permissions
) {

    public static AppUserPrincipal from(User user, UUID sessionId) {
        Set<String> roleCodes = user.getRoles().stream().map(Role::getCode).collect(Collectors.toSet());
        Set<String> perms = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getCode())
                .collect(Collectors.toSet());
        return new AppUserPrincipal(user.getId(), sessionId, user.getCompanyId(), user.getEmail(),
                user.getFullName(), user.isSuperAdmin(), roleCodes, perms);
    }

    public boolean hasPermission(String permission) {
        return superAdmin || permissions.contains(permission);
    }
}
