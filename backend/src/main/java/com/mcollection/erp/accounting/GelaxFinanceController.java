package com.mcollection.erp.accounting;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@RestController
public class GelaxFinanceController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public GelaxFinanceController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // --------------------------------------------------------- Dashboard Operations

    @GetMapping("/api/v1/dashboard/operations")
    @PreAuthorize("isAuthenticated()")
    public Map<String, Object> dashboardOperations() {
        LocalDate today = LocalDate.now(IST);
        OffsetDateTime startIst = today.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endIst = today.plusDays(1).atStartOfDay(IST).toOffsetDateTime();

        Long totalProducts = queryLong("SELECT COUNT(*) FROM products WHERE status <> 'ARCHIVED'");
        Long chinaProducts = queryLong("SELECT COUNT(*) FROM products WHERE status <> 'ARCHIVED' AND COALESCE(origin,'CHINA') = 'CHINA'");
        Long indiaProducts = queryLong("SELECT COUNT(*) FROM products WHERE status <> 'ARCHIVED' AND origin = 'INDIA'");

        // Today's Retail POS
        Map<String, Object> posToday = jdbc.queryForMap("""
                SELECT COUNT(*) AS bills,
                       COALESCE(SUM(grand_total), 0) AS sales_amount,
                       COALESCE(SUM(paid_total), 0) AS paid_amount,
                       COALESCE(SUM(balance_due), 0) AS pending_amount
                FROM sales
                WHERE status NOT IN ('CANCELLED', 'VOID')
                  AND created_at >= ? AND created_at < ?
                """, startIst, endIst);

        BigDecimal posPairsToday = queryDecimal("""
                SELECT COALESCE(SUM(si.qty), 0)
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                WHERE s.status NOT IN ('CANCELLED', 'VOID')
                  AND s.created_at >= ? AND s.created_at < ?
                """, startIst, endIst);

        // Today's Wholesale
        Map<String, Object> wsToday = jdbc.queryForMap("""
                SELECT COUNT(*) AS bills,
                       COALESCE(SUM(grand_total), 0) AS sales_amount,
                       COALESCE(SUM(paid_total), 0) AS paid_amount,
                       COALESCE(SUM(GREATEST(0, grand_total - paid_total - credit_note_total)), 0) AS pending_amount
                FROM wholesale_invoices
                WHERE status NOT IN ('CANCELLED', 'VOID')
                  AND invoice_date = ?
                """, today);

        BigDecimal wsPairsToday = queryDecimal("""
                SELECT COALESCE(SUM(wi.qty), 0)
                FROM wholesale_invoice_items wi
                JOIN wholesale_invoices w ON w.id = wi.invoice_id
                WHERE w.status NOT IN ('CANCELLED', 'VOID')
                  AND w.invoice_date = ?
                """, today);

        BigDecimal todaySalesAmount = bd(posToday.get("sales_amount")).add(bd(wsToday.get("sales_amount")));
        BigDecimal todayPaidAmount = bd(posToday.get("paid_amount")).add(bd(wsToday.get("paid_amount")));
        BigDecimal todayPendingAmount = bd(posToday.get("pending_amount")).add(bd(wsToday.get("pending_amount")));
        long todayBills = numLong(posToday.get("bills")) + numLong(wsToday.get("bills"));
        BigDecimal todayPairsSold = posPairsToday.add(wsPairsToday);

        BigDecimal totalStockPairs = queryDecimal("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0)
                FROM stock_balances
                WHERE stock_status = 'SELLABLE'
                """);

        Long lowStockProducts = queryLong("""
                SELECT COUNT(*) FROM (
                    SELECT p.id, COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) AS avail
                    FROM products p
                    LEFT JOIN product_variants pv ON pv.product_id = p.id AND pv.status = 'ACTIVE'
                    LEFT JOIN stock_balances sb ON sb.variant_id = pv.id AND sb.stock_status = 'SELLABLE'
                    WHERE p.status = 'ACTIVE'
                    GROUP BY p.id
                    HAVING COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) > 0
                       AND COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) <= 5
                ) t
                """);

        Long outOfStockProducts = queryLong("""
                SELECT COUNT(*) FROM (
                    SELECT p.id, COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) AS avail
                    FROM products p
                    LEFT JOIN product_variants pv ON pv.product_id = p.id AND pv.status = 'ACTIVE'
                    LEFT JOIN stock_balances sb ON sb.variant_id = pv.id AND sb.stock_status = 'SELLABLE'
                    WHERE p.status = 'ACTIVE'
                    GROUP BY p.id
                    HAVING COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) <= 0
                ) t
                """);

        BigDecimal pendingPaymentsTotal = queryDecimal("""
                SELECT (SELECT COALESCE(SUM(balance_due), 0) FROM sales WHERE status NOT IN ('CANCELLED','VOID'))
                     + (SELECT COALESCE(SUM(GREATEST(0, grand_total - paid_total - credit_note_total)), 0) FROM wholesale_invoices WHERE status NOT IN ('CANCELLED','VOID'))
                """);

        Long totalCustomers = queryLong("SELECT COUNT(*) FROM customers");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("businessDate", today.toString());
        out.put("totalProducts", totalProducts);
        out.put("chinaProducts", chinaProducts);
        out.put("indiaProducts", indiaProducts);
        out.put("todaySalesAmount", todaySalesAmount);
        out.put("todayBills", todayBills);
        out.put("todayPairsSold", todayPairsSold);
        out.put("todayPaidAmount", todayPaidAmount);
        out.put("todayPendingAmount", todayPendingAmount);
        out.put("totalStockPairs", totalStockPairs);
        out.put("lowStockProducts", lowStockProducts);
        out.put("outOfStockProducts", outOfStockProducts);
        out.put("pendingPaymentsTotal", pendingPaymentsTotal);
        out.put("totalCustomers", totalCustomers);
        return out;
    }

    // --------------------------------------------------------- Consolidated Sales Report

    @GetMapping("/api/v1/finance/sales-report")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "') or hasAuthority('" + Permissions.POS_ACCESS + "')")
    public Map<String, Object> consolidatedSalesReport(
            @RequestParam(required = false, defaultValue = "today") String preset,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        LocalDate[] range = resolveDateRange(preset, from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        OffsetDateTime startTs = start.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endTs = end.plusDays(1).atStartOfDay(IST).toOffsetDateTime();

        // Retail POS items with origin
        List<Map<String, Object>> posItems = jdbc.queryForList("""
                SELECT s.id AS invoice_id, s.invoice_no, s.created_at AS sold_at, s.customer_name,
                       COALESCE(s.sales_channel, 'PHYSICAL_SHOP') AS sales_channel,
                       s.grand_total, s.paid_total, s.balance_due, s.payment_status,
                       (s.cgst_total + s.sgst_total + s.igst_total) AS gst_total,
                       si.qty, si.line_total,
                       COALESCE(si.origin, pv.origin, p.origin, 'CHINA') AS origin
                FROM sales s
                JOIN sale_items si ON si.sale_id = s.id
                LEFT JOIN product_variants pv ON pv.id = si.variant_id
                LEFT JOIN products p ON p.id = pv.product_id
                WHERE s.status NOT IN ('CANCELLED', 'VOID')
                  AND s.created_at >= ? AND s.created_at < ?
                ORDER BY s.created_at DESC
                """, startTs, endTs);

        // Wholesale items with origin
        List<Map<String, Object>> wsItems = jdbc.queryForList("""
                SELECT w.id AS invoice_id, w.invoice_no, w.invoice_date,
                       COALESCE(c.business_name, w.customer_name) AS customer_name,
                       w.grand_total, w.paid_total,
                       GREATEST(0, w.grand_total - w.paid_total - w.credit_note_total) AS balance_due,
                       CASE
                         WHEN GREATEST(0, w.grand_total - w.paid_total - w.credit_note_total) = 0 THEN 'PAID'
                         WHEN w.paid_total > 0 THEN 'PARTIALLY_PAID'
                         ELSE 'PENDING'
                       END AS payment_status,
                       (w.cgst_total + w.sgst_total + w.igst_total) AS gst_total,
                       wi.qty, wi.line_total,
                       COALESCE(wi.origin, pv.origin, p.origin, 'CHINA') AS origin
                FROM wholesale_invoices w
                LEFT JOIN customers c ON c.id = w.customer_id
                JOIN wholesale_invoice_items wi ON wi.invoice_id = w.id
                LEFT JOIN product_variants pv ON pv.id = wi.variant_id
                LEFT JOIN products p ON p.id = pv.product_id
                WHERE w.status NOT IN ('CANCELLED', 'VOID')
                  AND w.invoice_date >= ? AND w.invoice_date <= ?
                ORDER BY w.invoice_date DESC
                """, start, end);

        BigDecimal chinaSales = BigDecimal.ZERO;
        BigDecimal indiaSales = BigDecimal.ZERO;
        BigDecimal chinaPairs = BigDecimal.ZERO;
        BigDecimal indiaPairs = BigDecimal.ZERO;
        BigDecimal retailSales = BigDecimal.ZERO;
        BigDecimal wholesaleSales = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal totalPending = BigDecimal.ZERO;
        BigDecimal totalGst = BigDecimal.ZERO;

        Map<UUID, Map<String, Object>> invoiceMap = new LinkedHashMap<>();
        Map<String, BigDecimal> dailyTrendMap = new TreeMap<>();

        for (Map<String, Object> r : posItems) {
            UUID invId = (UUID) r.get("invoice_id");
            BigDecimal lineTotal = bd(r.get("line_total"));
            BigDecimal qty = bd(r.get("qty"));
            String origin = Objects.toString(r.get("origin"), "CHINA");

            if ("INDIA".equalsIgnoreCase(origin)) {
                indiaSales = indiaSales.add(lineTotal);
                indiaPairs = indiaPairs.add(qty);
            } else {
                chinaSales = chinaSales.add(lineTotal);
                chinaPairs = chinaPairs.add(qty);
            }

            if (!invoiceMap.containsKey(invId)) {
                BigDecimal gt = bd(r.get("grand_total"));
                BigDecimal pd = bd(r.get("paid_total"));
                BigDecimal due = bd(r.get("balance_due"));
                BigDecimal gst = bd(r.get("gst_total"));
                retailSales = retailSales.add(gt);
                totalPaid = totalPaid.add(pd);
                totalPending = totalPending.add(due);
                totalGst = totalGst.add(gst);

                String dateStr = r.get("sold_at") != null
                        ? OffsetDateTime.parse(r.get("sold_at").toString().replace(" ", "T")).atZoneSameInstant(IST).toLocalDate().toString()
                        : start.toString();
                dailyTrendMap.merge(dateStr, gt, BigDecimal::add);

                Map<String, Object> inv = new LinkedHashMap<>();
                inv.put("invoiceNo", r.get("invoice_no"));
                inv.put("channel", Objects.toString(r.get("sales_channel"), "PHYSICAL_SHOP"));
                inv.put("date", dateStr);
                inv.put("customerName", Objects.toString(r.get("customer_name"), "Walk-in"));
                inv.put("pairs", BigDecimal.ZERO);
                inv.put("totalAmount", gt);
                inv.put("paidAmount", pd);
                inv.put("balanceDue", due);
                inv.put("paymentStatus", r.get("payment_status"));
                inv.put("origins", new LinkedHashSet<String>());
                invoiceMap.put(invId, inv);
            }
            Map<String, Object> inv = invoiceMap.get(invId);
            inv.put("pairs", ((BigDecimal) inv.get("pairs")).add(qty));
            @SuppressWarnings("unchecked")
            Set<String> origins = (Set<String>) inv.get("origins");
            origins.add(origin);
        }

        for (Map<String, Object> r : wsItems) {
            UUID invId = (UUID) r.get("invoice_id");
            BigDecimal lineTotal = bd(r.get("line_total"));
            BigDecimal qty = bd(r.get("qty"));
            String origin = Objects.toString(r.get("origin"), "CHINA");

            if ("INDIA".equalsIgnoreCase(origin)) {
                indiaSales = indiaSales.add(lineTotal);
                indiaPairs = indiaPairs.add(qty);
            } else {
                chinaSales = chinaSales.add(lineTotal);
                chinaPairs = chinaPairs.add(qty);
            }

            if (!invoiceMap.containsKey(invId)) {
                BigDecimal gt = bd(r.get("grand_total"));
                BigDecimal pd = bd(r.get("paid_total"));
                BigDecimal due = bd(r.get("balance_due"));
                BigDecimal gst = bd(r.get("gst_total"));
                wholesaleSales = wholesaleSales.add(gt);
                totalPaid = totalPaid.add(pd);
                totalPending = totalPending.add(due);
                totalGst = totalGst.add(gst);

                String dateStr = String.valueOf(r.get("invoice_date"));
                dailyTrendMap.merge(dateStr, gt, BigDecimal::add);

                Map<String, Object> inv = new LinkedHashMap<>();
                inv.put("invoiceNo", r.get("invoice_no"));
                inv.put("channel", "WHOLESALE");
                inv.put("date", dateStr);
                inv.put("customerName", Objects.toString(r.get("customer_name"), "Wholesale"));
                inv.put("pairs", BigDecimal.ZERO);
                inv.put("totalAmount", gt);
                inv.put("paidAmount", pd);
                inv.put("balanceDue", due);
                inv.put("paymentStatus", r.get("payment_status"));
                inv.put("origins", new LinkedHashSet<String>());
                invoiceMap.put(invId, inv);
            }
            Map<String, Object> inv = invoiceMap.get(invId);
            inv.put("pairs", ((BigDecimal) inv.get("pairs")).add(qty));
            @SuppressWarnings("unchecked")
            Set<String> origins = (Set<String>) inv.get("origins");
            origins.add(origin);
        }

        // Payment mode breakdown (Retail POS)
        List<Map<String, Object>> paymentModes = jdbc.queryForList("""
                SELECT sp.method, COALESCE(SUM(sp.amount), 0) AS amount, COUNT(*) AS tx_count
                FROM sale_payments sp
                JOIN sales s ON s.id = sp.sale_id
                WHERE s.status NOT IN ('CANCELLED', 'VOID')
                  AND s.created_at >= ? AND s.created_at < ?
                GROUP BY sp.method
                ORDER BY amount DESC
                """, startTs, endTs);

        List<Map<String, Object>> dailyTrend = new ArrayList<>();
        dailyTrendMap.forEach((d, amt) -> dailyTrend.add(Map.of("date", d, "amount", amt)));

        BigDecimal totalSales = retailSales.add(wholesaleSales);
        BigDecimal totalPairs = chinaPairs.add(indiaPairs);

        Map<String, Map<String, Object>> channelMap = new LinkedHashMap<>();
        Set<String> allCustomers = new HashSet<>();
        for (Map<String, Object> inv : invoiceMap.values()) {
            String ch = Objects.toString(inv.get("channel"), "PHYSICAL_SHOP");
            String cust = Objects.toString(inv.get("customerName"), "Walk-in");
            allCustomers.add(cust + "|" + ch);
            Map<String, Object> chEntry = channelMap.computeIfAbsent(ch, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("channel", k);
                m.put("customersSet", new HashSet<String>());
                m.put("invoices", 0);
                m.put("pairs", BigDecimal.ZERO);
                m.put("amount", BigDecimal.ZERO);
                return m;
            });
            @SuppressWarnings("unchecked")
            Set<String> cSet = (Set<String>) chEntry.get("customersSet");
            cSet.add(cust);
            chEntry.put("invoices", ((Integer) chEntry.get("invoices")) + 1);
            chEntry.put("pairs", ((BigDecimal) chEntry.get("pairs")).add((BigDecimal) inv.get("pairs")));
            chEntry.put("amount", ((BigDecimal) chEntry.get("amount")).add((BigDecimal) inv.get("totalAmount")));
        }
        List<Map<String, Object>> byChannel = new ArrayList<>();
        for (Map<String, Object> chEntry : channelMap.values()) {
            @SuppressWarnings("unchecked")
            Set<String> cSet = (Set<String>) chEntry.remove("customersSet");
            chEntry.put("customers", cSet.size());
            byChannel.add(chEntry);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", start.toString());
        out.put("to", end.toString());
        out.put("preset", preset);
        out.put("chinaSales", chinaSales);
        out.put("indiaSales", indiaSales);
        out.put("chinaPairs", chinaPairs);
        out.put("indiaPairs", indiaPairs);
        out.put("totalSales", totalSales);
        out.put("totalBills", invoiceMap.size());
        out.put("totalCustomers", allCustomers.size());
        out.put("totalPairsSold", totalPairs);
        out.put("paidAmount", totalPaid);
        out.put("pendingAmount", totalPending);
        out.put("gstTotal", totalGst);
        out.put("byChannel", byChannel);
        out.put("byPaymentMode", paymentModes);
        out.put("dailyTrend", dailyTrend);
        out.put("invoices", new ArrayList<>(invoiceMap.values()));
        return out;
    }

    // --------------------------------------------------------- GST ON/OFF Toggle & POS Lookup

    @PostMapping("/api/v1/pos/settings/gst-toggle")
    @PreAuthorize("hasAuthority('" + Permissions.POS_MANAGE_SETTINGS + "')")
    public Map<String, Object> togglePosGst(@RequestBody Map<String, Object> body) {
        boolean enabled = Boolean.TRUE.equals(body.get("enabled"));
        int updated = jdbc.update("UPDATE pos_settings SET gst_enabled = ?, updated_at = NOW()", enabled);
        if (updated == 0) {
            throw new ApiExceptions.NotFoundException("POS settings not initialized.");
        }
        audit.record("POS_GST_TOGGLED", "POS_SETTINGS", null,
                Map.of("gstEnabled", enabled));
        return Map.of("gstEnabled", enabled);
    }

    @GetMapping("/api/v1/pos/products/lookup")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public Map<String, Object> posProductLookup(
            @RequestParam String code,
            @RequestParam(required = false) UUID warehouseId) {
        String trimmed = code != null ? code.trim() : "";
        if (trimmed.isEmpty()) {
            throw new ApiExceptions.ValidationException("Code is required");
        }
        // Extract token if full QR URL was scanned
        String tokenCandidate = trimmed;
        int qIdx = trimmed.lastIndexOf("/q/");
        if (qIdx >= 0) {
            tokenCandidate = trimmed.substring(qIdx + 3).replaceAll("[/?#].*$", "");
        }

        List<Map<String, Object>> prodRows = jdbc.queryForList("""
                SELECT p.id, p.code, p.name, COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin, p.quality_grade,
                       COALESCE(p.packaging_default, 'BOX') AS packaging_default,
                       p.main_image_id, p.hsn_code
                FROM products p
                LEFT JOIN product_variants pv ON pv.product_id = p.id
                LEFT JOIN product_qr_tokens t ON t.product_id = p.id AND t.is_active = TRUE
                LEFT JOIN barcodes b ON b.variant_id = pv.id
                WHERE UPPER(p.code) = UPPER(?)
                   OR UPPER(pv.sku) = UPPER(?)
                   OR t.token = ?
                   OR UPPER(b.barcode_value) = UPPER(?)
                LIMIT 1
                """, trimmed, trimmed, tokenCandidate, trimmed);

        if (prodRows.isEmpty()) {
            throw new ApiExceptions.NotFoundException("No product matched code: " + trimmed);
        }

        Map<String, Object> prod = prodRows.get(0);
        UUID productId = (UUID) prod.get("id");

        List<Map<String, Object>> variantRows = jdbc.queryForList("""
                SELECT pv.id AS variant_id, pv.sku, pv.size_value,
                       COALESCE(pv.packaging, 'BOX') AS packaging,
                       pv.selling_price,
                       w.name AS warehouse_name,
                       COALESCE(parent_loc.code, wl.code) AS rack_code,
                       wl.code AS shelf_code,
                       COALESCE(sb.on_hand_qty - sb.reserved_qty, 0) AS available_qty
                FROM product_variants pv
                LEFT JOIN stock_balances sb ON sb.variant_id = pv.id
                     AND sb.stock_status = 'SELLABLE'
                     AND (?::uuid IS NULL OR sb.warehouse_id = ?::uuid)
                LEFT JOIN warehouse_locations wl ON wl.id = sb.location_id
                LEFT JOIN warehouse_locations parent_loc ON parent_loc.id = wl.parent_id
                LEFT JOIN warehouses w ON w.id = sb.warehouse_id
                WHERE pv.product_id = ? AND pv.status = 'ACTIVE'
                ORDER BY pv.size_value, pv.packaging
                """, warehouseId, warehouseId, productId);

        Map<UUID, Map<String, Object>> variantsMap = new LinkedHashMap<>();
        for (Map<String, Object> vr : variantRows) {
            UUID vid = (UUID) vr.get("variant_id");
            Map<String, Object> vm = variantsMap.computeIfAbsent(vid, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("variantId", vid);
                m.put("sku", vr.get("sku"));
                m.put("sizeValue", vr.get("size_value"));
                m.put("packaging", vr.get("packaging"));
                m.put("sellingPrice", vr.get("selling_price"));
                m.put("availableQty", BigDecimal.ZERO);
                m.put("locations", new ArrayList<Map<String, Object>>());
                return m;
            });
            BigDecimal avail = bd(vr.get("available_qty"));
            if (avail.compareTo(BigDecimal.ZERO) > 0) {
                vm.put("availableQty", ((BigDecimal) vm.get("availableQty")).add(avail));
                if (vr.get("warehouse_name") != null) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> locs = (List<Map<String, Object>>) vm.get("locations");
                    locs.add(Map.of(
                            "warehouseName", vr.get("warehouse_name"),
                            "rackCode", Objects.toString(vr.get("rack_code"), ""),
                            "shelfCode", Objects.toString(vr.get("shelf_code"), ""),
                            "qty", avail
                    ));
                }
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("productId", productId);
        out.put("productCode", prod.get("code"));
        out.put("productName", prod.get("name"));
        out.put("modelName", prod.get("model_name"));
        out.put("origin", prod.get("origin"));
        out.put("qualityGrade", prod.get("quality_grade"));
        out.put("packagingDefault", prod.get("packaging_default"));
        out.put("mainImageId", prod.get("main_image_id"));
        out.put("hsnCode", prod.get("hsn_code"));
        out.put("variants", new ArrayList<>(variantsMap.values()));
        return out;
    }

    @GetMapping("/api/v1/pos/products/catalog")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<Map<String, Object>> posProductCatalog(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID warehouseId) {
        String search = q != null ? q.trim().toLowerCase(Locale.ROOT) : "";
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id AS product_id, p.code AS product_code, p.name AS product_name,
                       COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin,
                       p.main_image_id, p.hsn_code,
                       COALESCE(p.packaging_default, 'BOX') AS packaging_default,
                       pv.id AS variant_id, pv.sku, pv.size_value,
                       COALESCE(pv.packaging, 'BOX') AS packaging,
                       COALESCE(pv.selling_price, 0) AS selling_price,
                       w.name AS warehouse_name,
                       COALESCE(parent_loc.code, wl.code) AS rack_code,
                       wl.code AS shelf_code,
                       COALESCE(sb.on_hand_qty - sb.reserved_qty, 0) AS available_qty
                FROM products p
                JOIN product_variants pv ON pv.product_id = p.id AND pv.status = 'ACTIVE'
                LEFT JOIN stock_balances sb ON sb.variant_id = pv.id
                     AND sb.stock_status = 'SELLABLE'
                     AND (?::uuid IS NULL OR sb.warehouse_id = ?::uuid)
                LEFT JOIN warehouse_locations wl ON wl.id = sb.location_id
                LEFT JOIN warehouse_locations parent_loc ON parent_loc.id = wl.parent_id
                LEFT JOIN warehouses w ON w.id = sb.warehouse_id
                WHERE p.status = 'ACTIVE'
                ORDER BY p.name, pv.size_value, pv.packaging
                """, warehouseId, warehouseId);

        Map<UUID, Map<String, Object>> productMap = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String name = Objects.toString(r.get("product_name"), "");
            String model = Objects.toString(r.get("model_name"), "");
            String code = Objects.toString(r.get("product_code"), "");
            String sku = Objects.toString(r.get("sku"), "");
            if (!search.isEmpty()
                    && !name.toLowerCase(Locale.ROOT).contains(search)
                    && !model.toLowerCase(Locale.ROOT).contains(search)
                    && !code.toLowerCase(Locale.ROOT).contains(search)
                    && !sku.toLowerCase(Locale.ROOT).contains(search)) {
                continue;
            }
            UUID pid = (UUID) r.get("product_id");
            Map<String, Object> prod = productMap.computeIfAbsent(pid, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("productId", pid);
                m.put("productCode", code);
                m.put("productName", name);
                m.put("modelName", model);
                m.put("origin", r.get("origin"));
                m.put("mainImageId", r.get("main_image_id"));
                m.put("hsnCode", r.get("hsn_code"));
                m.put("packagingDefault", r.get("packaging_default"));
                m.put("totalAvailablePairs", BigDecimal.ZERO);
                m.put("variantsMap", new LinkedHashMap<UUID, Map<String, Object>>());
                return m;
            });
            UUID vid = (UUID) r.get("variant_id");
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Object>> vMap = (Map<UUID, Map<String, Object>>) prod.get("variantsMap");
            Map<String, Object> vEntry = vMap.computeIfAbsent(vid, k -> {
                Map<String, Object> vm = new LinkedHashMap<>();
                vm.put("variantId", vid);
                vm.put("sku", sku);
                vm.put("sizeValue", Objects.toString(r.get("size_value"), "STD"));
                vm.put("packaging", r.get("packaging"));
                vm.put("sellingPrice", bd(r.get("selling_price")));
                vm.put("availableQty", BigDecimal.ZERO);
                vm.put("locations", new ArrayList<Map<String, Object>>());
                return vm;
            });
            BigDecimal avail = bd(r.get("available_qty"));
            if (avail.compareTo(BigDecimal.ZERO) > 0) {
                vEntry.put("availableQty", ((BigDecimal) vEntry.get("availableQty")).add(avail));
                prod.put("totalAvailablePairs", ((BigDecimal) prod.get("totalAvailablePairs")).add(avail));
                if (r.get("warehouse_name") != null) {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> locs = (List<Map<String, Object>>) vEntry.get("locations");
                    locs.add(Map.of(
                            "warehouseName", r.get("warehouse_name"),
                            "rackCode", Objects.toString(r.get("rack_code"), ""),
                            "shelfCode", Objects.toString(r.get("shelf_code"), ""),
                            "qty", avail
                    ));
                }
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> prod : productMap.values()) {
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Object>> vMap = (Map<UUID, Map<String, Object>>) prod.remove("variantsMap");
            prod.put("variants", new ArrayList<>(vMap.values()));
            out.add(prod);
        }
        return out;
    }

    @GetMapping("/api/v1/pos/customers/search")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<Map<String, Object>> posCustomerSearch(@RequestParam(required = false) String q) {
        String like = (q == null || q.isBlank()) ? "%" : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        return jdbc.queryForList("""
                SELECT id, business_name AS name, mobile, billing_address AS address,
                       city, state, pincode, gstin
                FROM customers
                WHERE status = 'ACTIVE'
                  AND (lower(business_name) LIKE ? OR lower(mobile) LIKE ?)
                ORDER BY business_name
                LIMIT 15
                """, like, like);
    }

    @GetMapping("/api/v1/finance/pending-payments")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "') or hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<Map<String, Object>> pendingPayments(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String q) {
        LocalDate today = LocalDate.now(IST);
        String query = q != null ? q.trim().toLowerCase(Locale.ROOT) : "";

        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT invoice_no, customer_name, customer_mobile,
                       COALESCE(sales_channel, 'PHYSICAL_SHOP') AS sales_channel,
                       (created_at AT TIME ZONE 'Asia/Kolkata')::date AS invoice_date,
                       grand_total, paid_total, balance_due, payment_status
                FROM sales
                WHERE status NOT IN ('CANCELLED', 'VOID') AND balance_due > 0
                UNION ALL
                SELECT w.invoice_no,
                       COALESCE(c.business_name, w.customer_name) AS customer_name,
                       c.mobile AS customer_mobile,
                       'WHOLESALE' AS sales_channel,
                       w.invoice_date,
                       w.grand_total, w.paid_total,
                       GREATEST(0, w.grand_total - w.paid_total - w.credit_note_total) AS balance_due,
                       CASE WHEN w.paid_total > 0 THEN 'PARTIALLY_PAID' ELSE 'UNPAID' END AS payment_status
                FROM wholesale_invoices w
                LEFT JOIN customers c ON c.id = w.customer_id
                WHERE w.status NOT IN ('CANCELLED', 'VOID')
                  AND GREATEST(0, w.grand_total - w.paid_total - w.credit_note_total) > 0
                ORDER BY invoice_date DESC
                """);

        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String dateStr = String.valueOf(r.get("invoice_date"));
            if (from != null && !from.isBlank() && dateStr.compareTo(from) < 0) continue;
            if (to != null && !to.isBlank() && dateStr.compareTo(to) > 0) continue;
            String cust = Objects.toString(r.get("customer_name"), "Walk-in");
            String mob = Objects.toString(r.get("customer_mobile"), "");
            String invNo = Objects.toString(r.get("invoice_no"), "");
            if (!query.isEmpty() && !cust.toLowerCase(Locale.ROOT).contains(query)
                    && !mob.toLowerCase(Locale.ROOT).contains(query)
                    && !invNo.toLowerCase(Locale.ROOT).contains(query)) {
                continue;
            }
            LocalDate invDate = LocalDate.parse(dateStr);
            long days = Math.max(0, java.time.temporal.ChronoUnit.DAYS.between(invDate, today));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("invoiceNo", invNo);
            item.put("customerName", cust);
            item.put("customerMobile", mob);
            item.put("salesChannel", r.get("sales_channel"));
            item.put("invoiceDate", dateStr);
            item.put("grandTotal", bd(r.get("grand_total")));
            item.put("paidTotal", bd(r.get("paid_total")));
            item.put("balanceDue", bd(r.get("balance_due")));
            item.put("paymentStatus", r.get("payment_status"));
            item.put("daysOutstanding", days);
            out.add(item);
        }
        return out;
    }

    // --------------------------------------------------------- Admin-Only Profitability & P&L

    @GetMapping("/api/v1/admin/profitability/summary")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public Map<String, Object> adminProfitabilitySummary(
            @RequestParam(required = false, defaultValue = "thisMonth") String preset,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        LocalDate[] range = resolveDateRange(preset, from, to);
        LocalDate start = range[0];
        LocalDate end = range[1];
        OffsetDateTime startTs = start.atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endTs = end.plusDays(1).atStartOfDay(IST).toOffsetDateTime();

        List<Map<String, Object>> posRows = jdbc.queryForList("""
                SELECT COALESCE(si.origin, pv.origin, p.origin, 'CHINA') AS origin,
                       COALESCE(SUM(si.line_total), 0) AS gross_sales,
                       COALESCE(SUM(CASE WHEN si.taxable_value > 0 THEN si.taxable_value ELSE si.line_total END), 0) AS net_revenue,
                       COALESCE(SUM(COALESCE(si.cogs_total, COALESCE(vcb.avg_cost, 0) * si.qty)), 0) AS cogs
                FROM sale_items si
                JOIN sales s ON s.id = si.sale_id
                LEFT JOIN product_variants pv ON pv.id = si.variant_id
                LEFT JOIN products p ON p.id = pv.product_id
                LEFT JOIN variant_cost_balances vcb ON vcb.variant_id = si.variant_id
                WHERE s.status NOT IN ('CANCELLED', 'VOID')
                  AND s.created_at >= ? AND s.created_at < ?
                GROUP BY 1
                """, startTs, endTs);

        BigDecimal chinaRevenue = BigDecimal.ZERO;
        BigDecimal chinaCogs = BigDecimal.ZERO;
        BigDecimal indiaRevenue = BigDecimal.ZERO;
        BigDecimal indiaCogs = BigDecimal.ZERO;
        BigDecimal grossSales = BigDecimal.ZERO;

        for (Map<String, Object> r : posRows) {
            BigDecimal gs = bd(r.get("gross_sales"));
            BigDecimal rev = bd(r.get("net_revenue"));
            BigDecimal cogs = bd(r.get("cogs"));
            grossSales = grossSales.add(gs);
            if ("INDIA".equalsIgnoreCase(Objects.toString(r.get("origin"), ""))) {
                indiaRevenue = indiaRevenue.add(rev);
                indiaCogs = indiaCogs.add(cogs);
            } else {
                chinaRevenue = chinaRevenue.add(rev);
                chinaCogs = chinaCogs.add(cogs);
            }
        }

        BigDecimal netRevenue = chinaRevenue.add(indiaRevenue);
        BigDecimal totalCogs = chinaCogs.add(indiaCogs);
        BigDecimal grossProfit = netRevenue.subtract(totalCogs);
        BigDecimal grossMarginPct = netRevenue.signum() > 0
                ? grossProfit.multiply(BigDecimal.valueOf(100)).divide(netRevenue, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        BigDecimal salaryExpenses = queryDecimal("""
                SELECT COALESCE(SUM(amount), 0)
                FROM expense_records
                WHERE status IN ('APPROVED', 'POSTED', 'PAID')
                  AND category = 'SALARY'
                  AND expense_date >= ? AND expense_date <= ?
                """, start, end);

        BigDecimal otherExpenses = queryDecimal("""
                SELECT COALESCE(SUM(amount), 0)
                FROM expense_records
                WHERE status IN ('APPROVED', 'POSTED', 'PAID')
                  AND COALESCE(category, '') <> 'SALARY'
                  AND expense_date >= ? AND expense_date <= ?
                """, start, end);

        BigDecimal operatingExpenses = salaryExpenses.add(otherExpenses);
        BigDecimal netProfit = grossProfit.subtract(operatingExpenses);

        LocalDate todayIst = LocalDate.now(IST);
        BigDecimal pendingSalaries = queryDecimal("""
                SELECT COALESCE(SUM(remaining_amount), 0)
                FROM employee_salaries
                WHERE salary_year = ? AND salary_month = ?
                """, todayIst.getYear(), todayIst.getMonthValue());
        Long activeEmployees = queryLong("SELECT COUNT(*) FROM employees WHERE status = 'ACTIVE'");

        BigDecimal inventoryValuation = queryDecimal("""
                SELECT COALESCE(SUM(sb.on_hand_qty * COALESCE(vcb.avg_cost, 0)), 0)
                FROM stock_balances sb
                LEFT JOIN variant_cost_balances vcb ON vcb.variant_id = sb.variant_id
                WHERE sb.stock_status = 'SELLABLE'
                """);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("from", start.toString());
        out.put("to", end.toString());
        out.put("grossSales", grossSales);
        out.put("netRevenue", netRevenue);
        out.put("cogs", totalCogs);
        out.put("grossProfit", grossProfit);
        out.put("grossMarginPct", grossMarginPct);
        out.put("salaryExpenses", salaryExpenses);
        out.put("otherExpenses", otherExpenses);
        out.put("operatingExpenses", operatingExpenses);
        out.put("pendingSalaries", pendingSalaries);
        out.put("activeEmployees", activeEmployees);
        out.put("netProfit", netProfit);
        out.put("inventoryValuation", inventoryValuation);
        out.put("chinaRevenue", chinaRevenue);
        out.put("chinaProfit", chinaRevenue.subtract(chinaCogs));
        out.put("indiaRevenue", indiaRevenue);
        out.put("indiaProfit", indiaRevenue.subtract(indiaCogs));
        return out;
    }

    @GetMapping("/api/v1/admin/profitability/products")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public List<Map<String, Object>> adminProductProfitability(
            @RequestParam(required = false, defaultValue = "thisMonth") String preset,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {

        LocalDate[] range = resolveDateRange(preset, from, to);
        OffsetDateTime startTs = range[0].atStartOfDay(IST).toOffsetDateTime();
        OffsetDateTime endTs = range[1].plusDays(1).atStartOfDay(IST).toOffsetDateTime();

        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id AS product_id, p.code AS product_code, p.name AS product_name,
                       COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin,
                       COALESCE(SUM(si.qty), 0) AS units_sold,
                       COALESCE(SUM(CASE WHEN si.taxable_value > 0 THEN si.taxable_value ELSE si.line_total END), 0) AS revenue,
                       COALESCE(SUM(COALESCE(si.cogs_total, COALESCE(vcb.avg_cost, 0) * si.qty)), 0) AS cogs,
                       COALESCE(AVG(vcb.avg_cost), 0) AS avg_purchase_cost,
                       COALESCE(AVG(pv.selling_price), 0) AS avg_selling_price
                FROM products p
                LEFT JOIN product_variants pv ON pv.product_id = p.id
                LEFT JOIN variant_cost_balances vcb ON vcb.variant_id = pv.id
                LEFT JOIN sale_items si ON si.variant_id = pv.id
                LEFT JOIN sales s ON s.id = si.sale_id AND s.status NOT IN ('CANCELLED', 'VOID')
                     AND s.created_at >= ? AND s.created_at < ?
                WHERE p.status <> 'ARCHIVED'
                GROUP BY p.id, p.code, p.name, p.model_name, p.origin
                ORDER BY revenue DESC, p.name
                """, startTs, endTs);

        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            BigDecimal rev = bd(r.get("revenue"));
            BigDecimal cogs = bd(r.get("cogs"));
            BigDecimal profit = rev.subtract(cogs);
            BigDecimal marginPct = rev.signum() > 0
                    ? profit.multiply(BigDecimal.valueOf(100)).divide(rev, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productCode", r.get("product_code"));
            item.put("productName", r.get("product_name"));
            item.put("modelName", r.get("model_name"));
            item.put("origin", r.get("origin"));
            item.put("unitsSold", bd(r.get("units_sold")));
            item.put("avgPurchaseCost", bd(r.get("avg_purchase_cost")));
            item.put("avgSellingPrice", bd(r.get("avg_selling_price")));
            item.put("revenue", rev);
            item.put("cogs", cogs);
            item.put("profit", profit);
            item.put("marginPct", marginPct);
            out.add(item);
        }
        return out;
    }

    @GetMapping("/api/v1/admin/profitability/export.csv")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public ResponseEntity<byte[]> exportAdminProfitabilityCsv(
            @RequestParam(required = false, defaultValue = "thisMonth") String preset,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        List<Map<String, Object>> rows = adminProductProfitability(preset, from, to);
        StringBuilder sb = new StringBuilder();
        sb.append("Product Code,Product Name,Model,Origin,Units Sold,Avg Purchase Cost,Avg Selling Price,Revenue,COGS,Profit,Margin %\n");
        for (Map<String, Object> r : rows) {
            sb.append(csv(r.get("productCode"))).append(',')
              .append(csv(r.get("productName"))).append(',')
              .append(csv(r.get("modelName"))).append(',')
              .append(csv(r.get("origin"))).append(',')
              .append(r.get("unitsSold")).append(',')
              .append(r.get("avgPurchaseCost")).append(',')
              .append(r.get("avgSellingPrice")).append(',')
              .append(r.get("revenue")).append(',')
              .append(r.get("cogs")).append(',')
              .append(r.get("profit")).append(',')
              .append(r.get("marginPct")).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"gelax-admin-profitability.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    // --------------------------------------------------------- Helpers

    private LocalDate[] resolveDateRange(String preset, String from, String to) {
        LocalDate today = LocalDate.now(IST);
        if ("custom".equalsIgnoreCase(preset) && from != null && !from.isBlank() && to != null && !to.isBlank()) {
            return new LocalDate[]{LocalDate.parse(from), LocalDate.parse(to)};
        }
        return switch (preset == null ? "today" : preset.toLowerCase(Locale.ROOT)) {
            case "yesterday" -> new LocalDate[]{today.minusDays(1), today.minusDays(1)};
            case "last7" -> new LocalDate[]{today.minusDays(6), today};
            case "last30" -> new LocalDate[]{today.minusDays(29), today};
            case "thismonth" -> new LocalDate[]{today.withDayOfMonth(1), today};
            case "previousmonth" -> {
                LocalDate prevStart = today.minusMonths(1).withDayOfMonth(1);
                yield new LocalDate[]{prevStart, prevStart.withDayOfMonth(prevStart.lengthOfMonth())};
            }
            default -> new LocalDate[]{today, today};
        };
    }

    private Long queryLong(String sql, Object... args) {
        Long val = jdbc.queryForObject(sql, Long.class, args);
        return val != null ? val : 0L;
    }

    private BigDecimal queryDecimal(String sql, Object... args) {
        BigDecimal val = jdbc.queryForObject(sql, BigDecimal.class, args);
        return val != null ? val : BigDecimal.ZERO;
    }

    private static BigDecimal bd(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal b) return b;
        return new BigDecimal(val.toString());
    }

    private static long numLong(Object val) {
        if (val == null) return 0L;
        if (val instanceof Number n) return n.longValue();
        return Long.parseLong(val.toString());
    }

    private static String csv(Object val) {
        String s = val == null ? "" : val.toString();
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
}
