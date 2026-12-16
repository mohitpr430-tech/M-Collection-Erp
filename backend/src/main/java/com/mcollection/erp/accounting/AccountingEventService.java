package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Accounting outbox: business modules call {@link #record} inside their own
 * transaction (Propagation.MANDATORY); the event commits iff the business
 * event commits. The drain loop posts vouchers exactly-once via the engine
 * (conditional claim inside the posting transaction). FAILED events retry on
 * every cycle; after MAX_ATTEMPTS they move to DEAD_LETTER and wait for an
 * operator (requeue after fixing the cause, e.g. reopening a period).
 */
@Service
public class AccountingEventService {

    private static final Logger log = LoggerFactory.getLogger(AccountingEventService.class);
    static final int MAX_ATTEMPTS = 5;

    private final AccountingEventRepository events;
    private final AccountingPostingEngine engine;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public AccountingEventService(AccountingEventRepository events, AccountingPostingEngine engine,
                                  CompanyRepository companies, JdbcTemplate jdbc) {
        this.events = events;
        this.engine = engine;
        this.companies = companies;
        this.jdbc = jdbc;
    }

    /** Must run inside the business transaction (MANDATORY). Duplicate keys are no-ops. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void record(String sourceType, UUID sourceId, String eventType, Map<String, Object> payload) {
        AccountingEvent e = new AccountingEvent();
        e.setCompanyId(companies.requirePrimary().getId());
        e.setSourceType(sourceType);
        e.setSourceId(sourceId);
        e.setEventType(eventType);
        e.setIdempotencyKey(sourceType + ":" + eventType + ":" + sourceId);
        e.setPayload(payload);
        try {
            events.save(e);
        } catch (DataIntegrityViolationException dup) {
            log.info("accounting event already queued: {}", e.getIdempotencyKey());
        }
    }

    /** Drain loop: scheduler + manual trigger. Returns processed voucher count. */
    public int drain() {
        List<UUID> ids = jdbc.queryForList("""
                SELECT id::uuid FROM accounting_events
                WHERE status IN ('PENDING','FAILED')
                ORDER BY attempts, created_at
                LIMIT 200
                """, UUID.class);
        int posted = 0;
        for (UUID id : ids) {
            try {
                UUID voucherId = engine.process(id);
                if (voucherId != null) posted++;
            } catch (Exception ex) {
                log.warn("accounting event {} failed: {}", id, ex.getMessage());
                int attempts = attemptsOf(id);
                String status = attempts >= MAX_ATTEMPTS ? AccountingEvent.ST_DEAD : AccountingEvent.ST_FAILED;
                jdbc.update("UPDATE accounting_events SET status = ?, last_error = ? WHERE id = ?::uuid",
                        status, abbreviate(ex.getMessage()), id);
            }
        }
        return posted;
    }

    /** Scheduler — the single Spring poller decision documented in the audit. */
    @Scheduled(fixedDelay = 15000, initialDelay = 20000)
    public void scheduledDrain() {
        try {
            drain();
        } catch (Exception ex) {
            log.error("accounting drain failed", ex);
        }
    }

    private int attemptsOf(UUID id) {
        Integer a = jdbc.queryForObject(
                "SELECT attempts FROM accounting_events WHERE id = ?::uuid", Integer.class, id);
        return a == null ? 0 : a;
    }

    private static String abbreviate(String s) {
        if (s == null) return null;
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > 900 ? s.substring(0, 900) : s;
    }

    // ------------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public Map<String, Object> list(String status, int page, int size) {
        var pageable = org.springframework.data.domain.PageRequest.of(page, Math.min(size, 100));
        var rows = (status == null || status.isBlank())
                ? events.findByStatusInOrderByCreatedAtDesc(
                        List.of(AccountingEvent.ST_PENDING, AccountingEvent.ST_FAILED,
                                AccountingEvent.ST_DEAD))
                        .stream().map(this::view).toList()
                : events.findTop50ByStatusOrderByCreatedAtAsc(status).stream().map(this::view).toList();
        return Map.of("items", rows);
    }

    private Map<String, Object> view(AccountingEvent e) {
        return Map.of("id", e.getId(), "sourceType", e.getSourceType(), "sourceId", e.getSourceId(),
                "eventType", e.getEventType(), "status", e.getStatus(), "attempts", e.getAttempts(),
                "lastError", e.getLastError(), "voucherId", e.getVoucherId(),
                "createdAt", e.getCreatedAt().toString());
    }

    @Transactional
    public AccountingEvent requeue(UUID id) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        return engine.requeue(id);
    }

    /** Unposted source overview for the reconciliation screen: event stats. */
    @Transactional(readOnly = true)
    public Map<String, Object> stats() {
        List<Map<String, Object>> byStatus = jdbc.queryForList("""
                SELECT status, COUNT(*) AS count FROM accounting_events GROUP BY status
                """);
        List<Map<String, Object>> dead = jdbc.queryForList("""
                SELECT id::text, source_type, event_type, attempts, last_error, created_at
                FROM accounting_events WHERE status = 'DEAD_LETTER'
                ORDER BY created_at DESC LIMIT 50
                """);
        return Map.of("byStatus", byStatus, "deadLetters", dead);
    }
}
