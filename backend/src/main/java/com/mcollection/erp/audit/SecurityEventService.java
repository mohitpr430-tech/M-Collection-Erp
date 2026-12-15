package com.mcollection.erp.audit;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/** Records authentication/authorization security events. Never logs passwords. */
@Service
public class SecurityEventService {

    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String LOGIN_LOCKED = "LOGIN_LOCKED";
    public static final String LOGIN_RATE_LIMITED = "LOGIN_RATE_LIMITED";
    public static final String LOGOUT = "LOGOUT";
    public static final String PASSWORD_RESET_REQUESTED = "PASSWORD_RESET_REQUESTED";
    public static final String PASSWORD_RESET_COMPLETED = "PASSWORD_RESET_COMPLETED";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String USER_DEACTIVATED = "USER_DEACTIVATED";
    public static final String USER_ACTIVATED = "USER_ACTIVATED";

    private final SecurityEventRepository events;

    public SecurityEventService(SecurityEventRepository events) {
        this.events = events;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String eventType, String username, java.util.UUID userId, Map<String, Object> details) {
        SecurityEvent e = new SecurityEvent();
        e.setEventType(eventType);
        e.setUsername(username);
        e.setUserId(userId);
        HttpServletRequest req = currentRequest();
        if (req != null) {
            String xf = req.getHeader("X-Forwarded-For");
            e.setIpAddress(xf != null && !xf.isBlank() ? xf.split(",")[0].trim() : req.getRemoteAddr());
            String ua = req.getHeader("User-Agent");
            e.setUserAgent(ua != null && ua.length() > 300 ? ua.substring(0, 300) : ua);
        }
        if (details != null && !details.isEmpty()) {
            try {
                e.setDetails(new tools.jackson.databind.ObjectMapper().writeValueAsString(details));
            } catch (Exception ignored) { }
        }
        events.save(e);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }
}
