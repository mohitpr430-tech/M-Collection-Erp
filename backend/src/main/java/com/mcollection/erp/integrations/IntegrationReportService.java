package com.mcollection.erp.integrations;

import com.mcollection.erp.company.CompanyRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Integration dashboard — every number aggregates REAL rows (no invented
 * success percentages). Pending money and unverified syncs are reported as
 * what they are.
 */
@Service
public class IntegrationReportService {

    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;

    public IntegrationReportService(CompanyRepository companies, JdbcTemplate jdbc) {
        this.companies = companies;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public IntegrationsDtos.DashboardView dashboard() {
        UUID companyId = companies.requirePrimary().getId();
        Map<String, Object> channelsMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT connection_status, COUNT(*) AS n FROM sales_channels
                WHERE company_id = ?::uuid GROUP BY connection_status
                """, companyId).forEach(r -> channelsMap.put((String) r.get("connection_status"), r.get("n")));
        channelsMap.put("total", channelsMap.values().stream()
                .filter(v -> v instanceof Number).mapToLong(v -> ((Number) v).longValue()).sum());

        Map<String, Object> jobsMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT status, COUNT(*) AS n FROM channel_sync_jobs
                WHERE company_id = ?::uuid GROUP BY status
                """, companyId).forEach(r -> jobsMap.put((String) r.get("status"), r.get("n")));

        Map<String, Object> ordersMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT status, COUNT(*) AS n FROM external_orders
                WHERE company_id = ?::uuid GROUP BY status
                """, companyId).forEach(r -> ordersMap.put((String) r.get("status"), r.get("n")));
        ordersMap.put("pendingReview", count("""
                SELECT COUNT(*) FROM external_orders
                WHERE company_id = ?::uuid AND review_status = 'PENDING_REVIEW' AND status <> 'SYNC_ERROR'
                """, companyId));
        ordersMap.put("unmappedSkuLines", count("""
                SELECT COUNT(*) FROM external_order_items i
                JOIN external_orders o ON o.id = i.order_id
                WHERE o.company_id = ?::uuid AND i.mapping_status = 'UNMAPPED'
                """, companyId));

        Map<String, Object> webhooksMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT status, COUNT(*) AS n FROM webhook_events
                WHERE company_id = ?::uuid GROUP BY status
                """, companyId).forEach(r -> webhooksMap.put((String) r.get("status"), r.get("n")));

        Map<String, Object> errorsMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT resolution_status, COUNT(*) AS n FROM integration_error_logs
                WHERE company_id = ?::uuid GROUP BY resolution_status
                """, companyId).forEach(r -> errorsMap.put((String) r.get("resolution_status"), r.get("n")));

        Map<String, Object> inventoryMap = new HashMap<>();
        jdbc.queryForList("""
                SELECT result, COUNT(*) AS n FROM channel_inventory_sync_logs
                WHERE company_id = ?::uuid GROUP BY result
                """, companyId).forEach(r -> inventoryMap.put((String) r.get("result"), r.get("n")));
        inventoryMap.put("discrepancies", count("""
                SELECT COUNT(*) FROM channel_reconciliation_logs
                WHERE company_id = ?::uuid AND discrepancy <> 0
                """, companyId));

        return new IntegrationsDtos.DashboardView(channelsMap, jobsMap, ordersMap, webhooksMap,
                errorsMap, inventoryMap);
    }

    private long count(String sql, UUID companyId) {
        Long v = jdbc.queryForObject(sql, Long.class, companyId);
        return v == null ? 0 : v;
    }
}
