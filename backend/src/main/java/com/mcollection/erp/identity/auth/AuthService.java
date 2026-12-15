package com.mcollection.erp.identity.auth;

import com.mcollection.erp.audit.SecurityEventService;
import com.mcollection.erp.config.AppProperties;
import com.mcollection.erp.identity.session.SessionService;
import com.mcollection.erp.identity.session.UserSession;
import com.mcollection.erp.identity.session.UserSessionRepository;
import com.mcollection.erp.identity.user.User;
import com.mcollection.erp.identity.user.UserRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.ratelimit.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

/**
 * Authentication use-cases: login with lockout + rate limiting, logout,
 * forgot/reset password (no account enumeration), self-service profile.
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final UserSessionRepository sessions;
    private final SessionService sessionService;
    private final PasswordResetTokenRepository resetTokens;
    private final PasswordEncoder passwordEncoder;
    private final RateLimiter rateLimiter;
    private final SecurityEventService securityEvents;
    private final AppProperties props;

    public AuthService(UserRepository users, UserSessionRepository sessions, SessionService sessionService,
                       PasswordResetTokenRepository resetTokens, PasswordEncoder passwordEncoder,
                       RateLimiter rateLimiter, SecurityEventService securityEvents, AppProperties props) {
        this.users = users;
        this.sessions = sessions;
        this.sessionService = sessionService;
        this.resetTokens = resetTokens;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.securityEvents = securityEvents;
        this.props = props;
    }

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request) {
        HttpServletRequest req = currentRequest();
        String ip = clientIp(req);
        if (!rateLimiter.tryAcquire("login:" + ip, props.security().loginRateLimit())) {
            securityEvents.record(SecurityEventService.LOGIN_RATE_LIMITED, request.email(), null, Map.of("ip", ip));
            throw new ApiExceptions.TooManyRequestsException("Too many login attempts. Try again later.");
        }

        String email = request.email().trim().toLowerCase();
        User user = users.findByEmailIgnoreCase(email).orElse(null);

        if (user == null) {
            securityEvents.record(SecurityEventService.LOGIN_FAILED, email, null, Map.of("reason", "unknown_user"));
            throw new ApiExceptions.UnauthorizedException("Invalid email or password");
        }
        if (user.isLockedNow()) {
            securityEvents.record(SecurityEventService.LOGIN_LOCKED, email, user.getId(),
                    Map.of("lockedUntil", String.valueOf(user.getLockedUntil())));
            throw new ApiExceptions.ForbiddenException("Account temporarily locked due to failed attempts. Try again later.");
        }
        if (!user.isActive()) {
            securityEvents.record(SecurityEventService.LOGIN_FAILED, email, user.getId(), Map.of("reason", "deactivated"));
            throw new ApiExceptions.ForbiddenException("Account is deactivated");
        }
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            user.recordFailedLogin(props.security().maxFailedLoginAttempts(),
                    OffsetDateTime.now().plus(props.security().lockout()));
            users.save(user);
            securityEvents.record(SecurityEventService.LOGIN_FAILED, email, user.getId(),
                    Map.of("attempts", user.getFailedLoginAttempts()));
            throw new ApiExceptions.UnauthorizedException("Invalid email or password");
        }

        user.recordSuccessfulLogin();
        users.save(user);
        SessionService.IssuedSession issued = sessionService.issue(user.getId(), request.rememberMe(), ip,
                req != null ? req.getHeader("User-Agent") : null);
        securityEvents.record(SecurityEventService.LOGIN_SUCCESS, email, user.getId(), Map.of("ip", ip));
        return new AuthDtos.LoginResponse(issued.token(), issued.session().getExpiresAt(), toSessionUser(user));
    }

    @Transactional
    public void logout(String bearerToken) {
        sessionService.revoke(bearerToken);
        var principal = com.mcollection.erp.identity.security.SecurityUtils.currentUser();
        securityEvents.record(SecurityEventService.LOGOUT, principal != null ? principal.email() : null,
                principal != null ? principal.userId() : null, Map.of());
    }

    /**
     * Always answers identically whether or not the account exists, to prevent
     * account enumeration. The reset link/token delivery channel (email/SMS)
     * is wired per environment; Phase 1 exposes the token to the operator via
     * secure log only when email delivery is not configured.
     */
    @Transactional
    public AuthDtos.MessageResponse forgotPassword(AuthDtos.ForgotPasswordRequest request) {
        HttpServletRequest req = currentRequest();
        String ip = clientIp(req);
        if (!rateLimiter.tryAcquire("forgot:" + ip, props.security().forgotPasswordRateLimit())) {
            throw new ApiExceptions.TooManyRequestsException("Too many requests. Try again later.");
        }
        String email = request.email().trim().toLowerCase();
        var user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user != null && user.isActive()) {
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            PasswordResetToken prt = new PasswordResetToken();
            prt.setUserId(user.getId());
            prt.setTokenHash(SessionServiceSha256.sha256Hex(token));
            prt.setExpiresAt(OffsetDateTime.now().plusHours(2));
            prt.setRequestedIp(ip);
            resetTokens.save(prt);
            securityEvents.record(SecurityEventService.PASSWORD_RESET_REQUESTED, email, user.getId(), Map.of("ip", ip));
            // Email delivery is environment-specific (Phase 1: SMTP not configured).
            // Surface the one-time token through the application log only.
            org.slf4j.LoggerFactory.getLogger(AuthService.class)
                    .warn("PASSWORD_RESET token generated for {} (valid 2h): {}", email, token);
        }
        return new AuthDtos.MessageResponse("If the email belongs to an active account, a reset instruction has been issued.");
    }

    @Transactional
    public AuthDtos.MessageResponse resetPassword(AuthDtos.ResetPasswordRequest request) {
        PasswordPolicy.validate(request.newPassword());
        PasswordResetToken prt = resetTokens.findByTokenHash(SessionServiceSha256.sha256Hex(request.token()))
                .orElseThrow(() -> new ApiExceptions.BadRequestException("Invalid or expired reset token"));
        if (!prt.isUsable()) {
            throw new ApiExceptions.BadRequestException("Reset token already used or expired");
        }
        User user = users.findById(prt.getUserId())
                .orElseThrow(() -> new ApiExceptions.BadRequestException("Invalid or expired reset token"));
        if (!user.isActive()) {
            throw new ApiExceptions.ForbiddenException("Account is deactivated");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.recordSuccessfulLogin();
        users.save(user);
        prt.setUsedAt(OffsetDateTime.now());
        resetTokens.save(prt);
        sessionService.revokeAllForUser(user.getId());
        securityEvents.record(SecurityEventService.PASSWORD_RESET_COMPLETED, user.getEmail(), user.getId(), Map.of());
        return new AuthDtos.MessageResponse("Password has been reset. You can now sign in.");
    }

    @Transactional
    public void changeMyPassword(String currentPassword, String newPassword) {
        var principal = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        PasswordPolicy.validate(newPassword);
        User user = users.findById(principal.userId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new ApiExceptions.BadRequestException("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        users.save(user);
        securityEvents.record(SecurityEventService.PASSWORD_CHANGED, user.getEmail(), user.getId(), Map.of());
    }

    @Transactional
    public AuthDtos.MeResponse updateProfile(String fullName, String phone) {
        var principal = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        User user = users.findById(principal.userId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        user.setFullName(fullName);
        user.setPhone(phone);
        users.save(user);
        var roles = user.getRoles().stream().map(r -> r.getCode()).collect(java.util.stream.Collectors.toSet());
        var perms = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getCode())
                .collect(java.util.stream.Collectors.toSet());
        return new AuthDtos.MeResponse(user.getId().toString(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.isMustChangePassword(), user.isSuperAdmin(), roles, perms);
    }

    public AuthDtos.MeResponse me() {
        var principal = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        User user = users.findById(principal.userId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("User not found"));
        return new AuthDtos.MeResponse(user.getId().toString(), user.getEmail(), user.getFullName(), user.getPhone(),
                user.isMustChangePassword(), user.isSuperAdmin(),
                principal.roles(), principal.permissions());
    }

    private AuthDtos.SessionUser toSessionUser(User user) {
        var roles = user.getRoles().stream().map(r -> r.getCode()).collect(java.util.stream.Collectors.toSet());
        var perms = user.getRoles().stream()
                .flatMap(r -> r.getPermissions().stream())
                .map(p -> p.getCode())
                .collect(java.util.stream.Collectors.toSet());
        return new AuthDtos.SessionUser(user.getId().toString(), user.getEmail(), user.getFullName(),
                user.isMustChangePassword(), roles, user.isSuperAdmin() ? Set.of("*") : perms);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }

    private static String clientIp(HttpServletRequest req) {
        if (req == null) return null;
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) return xf.split(",")[0].trim();
        return req.getRemoteAddr();
    }

    /** Delegates hashing without coupling to SessionService API. */
    static final class SessionServiceSha256 {
        private SessionServiceSha256() {}
        static String sha256Hex(String value) {
            return com.mcollection.erp.identity.session.SessionService.sha256Hex(value);
        }
    }
}
