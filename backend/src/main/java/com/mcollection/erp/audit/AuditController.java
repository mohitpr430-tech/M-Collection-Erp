package com.mcollection.erp.audit;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Read-only audit trail API. No mutation endpoints exist for audit logs. */
@RestController
@RequestMapping("/api/v1/audit-logs")
@Tag(name = "Audit")
@SecurityRequirement(name = "bearerAuth")
public class AuditController {

    private final AuditLogRepository auditLogs;

    public AuditController(AuditLogRepository auditLogs) {
        this.auditLogs = auditLogs;
    }

    public record AuditView(String id, String actorUsername, String action, String entityType, String entityId,
                            String correlationId, String ipAddress, OffsetDateTime occurredAt, String details) {}

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.AUDIT_VIEW + "')")
    public PageResponse<AuditView> search(
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @PageableDefault(size = 25) Pageable pageable) {
        Page<AuditLog> page = auditLogs.search(entityType, entityId, action, actor, from, to,
                PageRequest.of(pageable.getPageNumber(), Math.min(pageable.getPageSize(), 100)));
        return PageResponse.of(page, AuditController::toView);
    }

    private static AuditView toView(AuditLog a) {
        return new AuditView(a.getId().toString(), a.getActorUsername(), a.getAction(), a.getEntityType(),
                a.getEntityId(), a.getCorrelationId(), a.getIpAddress(), a.getOccurredAt(), a.getDetails());
    }
}
