package com.mcollection.erp.identity.session;

import com.mcollection.erp.identity.security.AppUserPrincipal;
import com.mcollection.erp.identity.user.User;
import com.mcollection.erp.identity.user.UserRepository;
import com.mcollection.erp.identity.role.Role;
import com.mcollection.erp.identity.role.RoleRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Server-side session management: opaque 256-bit tokens, only SHA-256 hashes
 * stored. Login/validate/revoke supported; expiry enforced on every request.
 */
@Service
public class SessionService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserSessionRepository sessions;
    private final UserRepository users;
    private final RoleRepository roles;
    private final int sessionTtlHours;
    private final int rememberMeTtlHours;

    public SessionService(UserSessionRepository sessions, UserRepository users, RoleRepository roles,
                          @Value("${mc.security.session-ttl-hours}") int sessionTtlHours,
                          @Value("${mc.security.remember-me-ttl-hours}") int rememberMeTtlHours) {
        this.sessions = sessions;
        this.users = users;
        this.roles = roles;
        this.sessionTtlHours = sessionTtlHours;
        this.rememberMeTtlHours = rememberMeTtlHours;
    }

    public record IssuedSession(String token, UserSession session) {}

    @Transactional
    public IssuedSession issue(UUID userId, boolean rememberMe, String ip, String userAgent) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        UserSession s = new UserSession();
        s.setUserId(userId);
        s.setTokenHash(sha256Hex(token));
        OffsetDateTime now = OffsetDateTime.now();
        s.setExpiresAt(now.plusHours(rememberMe ? rememberMeTtlHours : sessionTtlHours));
        s.setLastSeenAt(now);
        s.setIpAddress(ip);
        s.setUserAgent(userAgent != null && userAgent.length() > 300 ? userAgent.substring(0, 300) : userAgent);
        sessions.save(s);
        return new IssuedSession(token, s);
    }

    @Transactional
    public UserSession validate(String token) {
        if (token == null || token.isBlank() || token.length() > 512) {
            throw new ApiExceptions.UnauthorizedException("Invalid session token");
        }
        UserSession s = sessions.findByTokenHash(sha256Hex(token))
                .orElseThrow(() -> new ApiExceptions.UnauthorizedException("Session not found"));
        if (!s.isUsable()) {
            throw new ApiExceptions.UnauthorizedException("Session expired or revoked");
        }
        // throttle last_seen updates to one per minute
        if (s.getLastSeenAt().isBefore(OffsetDateTime.now().minusMinutes(1))) {
            s.setLastSeenAt(OffsetDateTime.now());
        }
        return s;
    }

    @Transactional
    public void revoke(String token) {
        sessions.findByTokenHash(sha256Hex(token)).ifPresent(s -> {
            if (s.getRevokedAt() == null) s.setRevokedAt(OffsetDateTime.now());
        });
    }

    @Transactional
    public void revokeAllForUser(UUID userId) {
        sessions.revokeAllByUserIdAndRevokedAtIsNull(userId, OffsetDateTime.now());
    }

    @Transactional
    public AppUserPrincipal buildPrincipal(UserSession session) {
        User u = users.findById(session.getUserId())
                .orElseThrow(() -> new ApiExceptions.UnauthorizedException("User no longer exists"));
        if (!u.isActive()) {
            throw new ApiExceptions.UnauthorizedException("User is deactivated");
        }
        return AppUserPrincipal.from(u, session.getId());
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
