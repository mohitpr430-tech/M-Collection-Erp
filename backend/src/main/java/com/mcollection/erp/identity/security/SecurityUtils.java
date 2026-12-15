package com.mcollection.erp.identity.security;

import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

/**
 * Server-side authorization helpers. Frontend hiding is cosmetic —
 * every protected operation calls requirePermission here or via @PreAuthorize.
 */
public final class SecurityUtils {

    public static final String SYSTEM_ACTOR = "system";

    private SecurityUtils() {}

    /** @return the current principal, or null when unauthenticated (public endpoints). */
    public static AppUserPrincipal currentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal p) {
            return p;
        }
        return null;
    }

    public static AppUserPrincipal requireUser() {
        AppUserPrincipal p = currentUser();
        if (p == null) throw new ApiExceptions.UnauthorizedException("Authentication required");
        return p;
    }

    public static void requirePermission(String permission) {
        AppUserPrincipal p = requireUser();
        if (!p.hasPermission(permission)) {
            throw new ApiExceptions.ForbiddenException("Missing permission: " + permission);
        }
    }

    public static boolean hasPermission(String permission) {
        AppUserPrincipal p = currentUser();
        return p != null && p.hasPermission(permission);
    }

    /** Actor name for audit records ('system' for bootstrap). */
    public static String actorName() {
        AppUserPrincipal p = currentUser();
        return p != null ? p.email() : SYSTEM_ACTOR;
    }

    public static List<GrantedAuthority> toAuthorities(AppUserPrincipal principal) {
        var list = new java.util.ArrayList<GrantedAuthority>();
        for (String role : principal.roles()) {
            list.add(new SimpleGrantedAuthority("ROLE_" + role));
        }
        for (String perm : principal.permissions()) {
            list.add(new SimpleGrantedAuthority(perm));
        }
        return list;
    }
}
