package com.mcollection.erp.audit;

import tools.jackson.databind.ObjectMapper;
import com.mcollection.erp.identity.security.AppUserPrincipal;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Map;

/**
 * Writes immutable audit records inside the caller's transaction, capturing
 * actor, correlation ID, IP and user agent. Secrets (passwords, tokens) must
 * never be placed in details — callers pass business metadata only.
 */
@Service
public class AuditService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final AuditLogRepository auditLogs;

    public AuditService(AuditLogRepository auditLogs) {
        this.auditLogs = auditLogs;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(String action, String entityType, Object entityId, Map<String, Object> details) {
        AuditLog log = new AuditLog();
        AppUserPrincipal actor = SecurityUtils.currentUser();
        if (actor != null) {
            log.setActorUserId(actor.userId());
            log.setActorUsername(actor.email());
        } else {
            log.setActorUsername(SecurityUtils.SYSTEM_ACTOR);
        }
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId != null ? String.valueOf(entityId) : null);
        log.setCorrelationId(MDC.get(CorrelationIdFilter.MDC_KEY));
        HttpServletRequest req = currentRequest();
        if (req != null) {
            log.setIpAddress(clientIp(req));
            String ua = req.getHeader("User-Agent");
            log.setUserAgent(ua != null && ua.length() > 300 ? ua.substring(0, 300) : ua);
        }
        if (details != null && !details.isEmpty()) {
            try {
                log.setDetails(MAPPER.writeValueAsString(details));
            } catch (Exception e) {
                log.setDetails("{\"serializationError\":true}");
            }
        }
        auditLogs.save(log);
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes sra) {
            return sra.getRequest();
        }
        return null;
    }

    private static String clientIp(HttpServletRequest req) {
        String xf = req.getHeader("X-Forwarded-For");
        if (xf != null && !xf.isBlank()) {
            return xf.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
