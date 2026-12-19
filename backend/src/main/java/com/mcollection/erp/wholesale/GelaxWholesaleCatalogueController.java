package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.integrations.GelaxWhatsAppService;
import com.mcollection.erp.product.media.ProductMedia;
import com.mcollection.erp.product.media.ProductMediaRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.storage.StorageService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

@RestController
@RequestMapping("/api/v1/wholesale")
public class GelaxWholesaleCatalogueController {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final JdbcTemplate jdbc;
    private final CompanyRepository companies;
    private final ProductMediaRepository mediaRepo;
    private final StorageService storage;
    private final AuditService audit;
    private final GelaxWhatsAppService whatsapp;

    public GelaxWholesaleCatalogueController(JdbcTemplate jdbc,
                                             CompanyRepository companies,
                                             ProductMediaRepository mediaRepo,
                                             StorageService storage,
                                             AuditService audit,
                                             GelaxWhatsAppService whatsapp) {
        this.jdbc = jdbc;
        this.companies = companies;
        this.mediaRepo = mediaRepo;
        this.storage = storage;
        this.audit = audit;
        this.whatsapp = whatsapp;
    }

    // --------------------------------------------------------- 1. Customer 360° Profile

    @GetMapping("/customers/{id}/profile")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public Map<String, Object> customerProfile(@PathVariable UUID id) {
        List<Map<String, Object>> custRows = jdbc.queryForList("""
                SELECT c.*, cc.name AS category_name
                FROM customers c
                LEFT JOIN customer_categories cc ON cc.id = c.category_id
                WHERE c.id = ?
                """, id);
        if (custRows.isEmpty()) throw new ApiExceptions.NotFoundException("Customer not found");
        Map<String, Object> cust = custRows.get(0);

        List<Map<String, Object>> invoices = jdbc.queryForList("""
                SELECT invoice_no, invoice_date, status, grand_total, paid_total,
                       GREATEST(0, grand_total - paid_total - credit_note_total) AS balance_due
                FROM wholesale_invoices
                WHERE customer_id = ? AND status <> 'CANCELLED'
                ORDER BY invoice_date DESC
                """, id);

        BigDecimal totalValue = BigDecimal.ZERO;
        BigDecimal totalPaid = BigDecimal.ZERO;
        BigDecimal outstanding = BigDecimal.ZERO;
        Object lastDate = null;

        for (Map<String, Object> inv : invoices) {
            totalValue = totalValue.add(bd(inv.get("grand_total")));
            totalPaid = totalPaid.add(bd(inv.get("paid_total")));
            outstanding = outstanding.add(bd(inv.get("balance_due")));
            if (lastDate == null) lastDate = inv.get("invoice_date");
        }

        // Also include POS Wholesale/Reseller sales matching customer mobile
        String mobile = Objects.toString(cust.get("mobile"), "");
        List<Map<String, Object>> posOrders = mobile.isBlank() ? List.of() : jdbc.queryForList("""
                SELECT invoice_no, (created_at AT TIME ZONE 'Asia/Kolkata')::date AS invoice_date,
                       sales_channel, payment_status AS status, grand_total, paid_total, balance_due
                FROM sales
                WHERE customer_mobile = ? AND status <> 'CANCELLED'
                ORDER BY created_at DESC
                """, mobile);

        for (Map<String, Object> s : posOrders) {
            totalValue = totalValue.add(bd(s.get("grand_total")));
            totalPaid = totalPaid.add(bd(s.get("paid_total")));
            outstanding = outstanding.add(bd(s.get("balance_due")));
            if (lastDate == null) lastDate = s.get("invoice_date");
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("customer", cust);
        out.put("totalOrders", invoices.size() + posOrders.size());
        out.put("totalPurchaseValue", totalValue);
        out.put("totalPaidAmount", totalPaid);
        out.put("outstandingBalance", outstanding);
        out.put("lastPurchaseDate", lastDate);
        out.put("wholesaleInvoices", invoices);
        out.put("posInvoices", posOrders);
        return out;
    }

    // --------------------------------------------------------- 2. Wholesale Product Catalogue (Strictly No Financials)

    @GetMapping("/catalogue/items")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public List<Map<String, Object>> catalogueItems(
            @RequestParam(required = false, defaultValue = "ALL") String origin,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID brandId,
            @RequestParam(required = false, defaultValue = "true") boolean inStockOnly,
            @RequestParam(required = false) String sizeValue,
            @RequestParam(required = false) String q) {
        return fetchCatalogueItems(origin, categoryId, brandId, inStockOnly, sizeValue, q, null);
    }

    @PostMapping(value = "/catalogue/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    @Transactional
    public ResponseEntity<byte[]> generateCataloguePdf(@RequestBody(required = false) Map<String, Object> req) {
        String origin = req != null ? Objects.toString(req.get("origin"), "ALL") : "ALL";
        UUID categoryId = req != null && req.get("categoryId") != null && !String.valueOf(req.get("categoryId")).isBlank()
                ? UUID.fromString(String.valueOf(req.get("categoryId"))) : null;
        UUID brandId = req != null && req.get("brandId") != null && !String.valueOf(req.get("brandId")).isBlank()
                ? UUID.fromString(String.valueOf(req.get("brandId"))) : null;
        boolean inStockOnly = req == null || req.get("inStockOnly") == null || Boolean.TRUE.equals(req.get("inStockOnly"));
        String sizeValue = req != null && req.get("sizeValue") != null ? String.valueOf(req.get("sizeValue")) : null;
        String q = req != null && req.get("q") != null ? String.valueOf(req.get("q")) : null;

        Set<UUID> selectedIds = null;
        if (req != null && req.get("productIds") instanceof List<?> rawList && !rawList.isEmpty()) {
            selectedIds = new HashSet<>();
            for (Object o : rawList) selectedIds.add(UUID.fromString(String.valueOf(o)));
        }

        List<Map<String, Object>> items = fetchCatalogueItems(origin, categoryId, brandId, inStockOnly, sizeValue, q, selectedIds);
        List<PdfCatalogueBuilder.CatalogueItem> pdfItems = new ArrayList<>();

        for (Map<String, Object> item : items) {
            byte[] imgBytes = null;
            UUID mainImgId = (UUID) item.get("mainImageId");
            if (mainImgId != null) {
                try {
                    Optional<ProductMedia> media = mediaRepo.findById(mainImgId);
                    if (media.isPresent()) {
                        try (var in = storage.open(media.get().getStorageKey())) {
                            imgBytes = in.readAllBytes();
                        }
                    }
                } catch (Exception ignored) {}
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> sizes = (List<Map<String, Object>>) item.get("sizes");
            List<String> sizeParts = new ArrayList<>();
            for (Map<String, Object> s : sizes) {
                sizeParts.add("Sz " + s.get("sizeValue") + ": " + s.get("availableQty"));
            }
            String pkg = "WITHOUT_BOX".equals(item.get("packaging")) ? "Without Box" : "With Box";
            pdfItems.add(new PdfCatalogueBuilder.CatalogueItem(
                    String.valueOf(item.get("productCode")),
                    String.valueOf(item.get("productName")),
                    String.valueOf(item.get("modelName")),
                    String.valueOf(item.get("origin")),
                    pkg,
                    String.valueOf(item.get("totalAvailablePairs")),
                    String.join(" | ", sizeParts),
                    imgBytes
            ));
        }

        String ts = OffsetDateTime.now(IST).format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"));
        String filterSummary = "Origin: " + origin + (inStockOnly ? " | In-Stock Only" : " | All Stock");
        byte[] pdfBytes = PdfCatalogueBuilder.build(ts, filterSummary, pdfItems);

        audit.record("CATALOGUE_PDF_GENERATED", "WHOLESALE_CATALOGUE", null,
                Map.of("origin", origin, "productCount", pdfItems.size(), "inStockOnly", inStockOnly));

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"GELAX-Wholesale-Catalogue.pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
    }

    @PostMapping("/catalogue/share-whatsapp")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    @Transactional
    public Map<String, Object> shareCatalogueWhatsApp(@RequestBody Map<String, String> req) {
        String phone = req.get("phone");
        String customerName = req.getOrDefault("customerName", "Partner");
        String note = req.getOrDefault("note", "Please find our latest GELAX Footwear Wholesale Product Catalogue attached.");
        audit.record("CATALOGUE_SHARED_WHATSAPP", "WHOLESALE_CATALOGUE", null,
                Map.of("customerName", customerName, "phone", Objects.toString(phone, "")));
        return whatsapp.dispatchEvent(
                "WHOLESALE_ORDER",
                "WHOLESALE",
                customerName,
                phone,
                Map.of("order_no", "CATALOGUE", "purchase_date", LocalDate.now(IST).toString(), "payment_status", note),
                "CATALOGUE",
                null,
                null
        );
    }

    private List<Map<String, Object>> fetchCatalogueItems(
            String originFilter, UUID categoryId, UUID brandId,
            boolean inStockOnly, String sizeFilter, String query, Set<UUID> selectedIds) {
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String sz = sizeFilter != null ? sizeFilter.trim().toLowerCase(Locale.ROOT) : "";

        // STRICTLY excludes selling_price, cost, profit, and rack/shelf locations
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id AS product_id, p.code AS product_code, p.name AS product_name,
                       COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin,
                       COALESCE(p.packaging_default, 'BOX') AS packaging,
                       p.main_image_id, p.category_id, p.brand_id,
                       pv.id AS variant_id, pv.size_value,
                       COALESCE(SUM(sb.on_hand_qty - sb.reserved_qty), 0) AS available_qty
                FROM products p
                JOIN product_variants pv ON pv.product_id = p.id AND pv.status = 'ACTIVE'
                LEFT JOIN stock_balances sb ON sb.variant_id = pv.id AND sb.stock_status = 'SELLABLE'
                WHERE p.status = 'ACTIVE'
                  AND (?::uuid IS NULL OR p.category_id = ?::uuid)
                  AND (?::uuid IS NULL OR p.brand_id = ?::uuid)
                GROUP BY p.id, p.code, p.name, p.model_name, p.origin, p.packaging_default,
                         p.main_image_id, p.category_id, p.brand_id, pv.id, pv.size_value
                ORDER BY p.name, pv.size_value
                """, categoryId, categoryId, brandId, brandId);

        Map<UUID, Map<String, Object>> map = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            UUID pid = (UUID) r.get("product_id");
            if (selectedIds != null && !selectedIds.contains(pid)) continue;
            String orig = String.valueOf(r.get("origin"));
            if (originFilter != null && !"ALL".equalsIgnoreCase(originFilter) && !orig.equalsIgnoreCase(originFilter)) continue;

            String name = String.valueOf(r.get("product_name"));
            String code = String.valueOf(r.get("product_code"));
            String model = String.valueOf(r.get("model_name"));
            if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)
                    && !code.toLowerCase(Locale.ROOT).contains(q)
                    && !model.toLowerCase(Locale.ROOT).contains(q)) continue;

            String sizeVal = Objects.toString(r.get("size_value"), "STD");
            if (!sz.isEmpty() && !sizeVal.toLowerCase(Locale.ROOT).equals(sz)) continue;

            BigDecimal avail = bd(r.get("available_qty")).max(BigDecimal.ZERO);
            if (inStockOnly && avail.signum() <= 0) continue;

            Map<String, Object> prod = map.computeIfAbsent(pid, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("productId", pid);
                m.put("productCode", code);
                m.put("productName", name);
                m.put("modelName", model);
                m.put("origin", orig);
                m.put("packaging", r.get("packaging"));
                m.put("mainImageId", r.get("main_image_id"));
                m.put("totalAvailablePairs", BigDecimal.ZERO);
                m.put("sizes", new ArrayList<Map<String, Object>>());
                return m;
            });

            @SuppressWarnings("unchecked")
            List<Map<String, Object>> sizes = (List<Map<String, Object>>) prod.get("sizes");
            sizes.add(Map.of("variantId", r.get("variant_id"), "sizeValue", sizeVal, "availableQty", avail));
            prod.put("totalAvailablePairs", ((BigDecimal) prod.get("totalAvailablePairs")).add(avail));
        }
        return new ArrayList<>(map.values());
    }

    // --------------------------------------------------------- 3. Wholesale Product Enquiries

    @GetMapping("/enquiries")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public List<Map<String, Object>> listEnquiries(@RequestParam(required = false) String status) {
        return jdbc.queryForList("""
                SELECT we.*,
                       COALESCE((
                           SELECT SUM(sb.on_hand_qty - sb.reserved_qty)
                           FROM stock_balances sb
                           WHERE sb.variant_id = we.variant_id AND sb.stock_status = 'SELLABLE'
                       ), 0) AS live_available_qty
                FROM wholesale_enquiries we
                WHERE (?::text IS NULL OR we.status = ?::text)
                ORDER BY we.created_at DESC
                """, status != null && !status.isBlank() ? status : null,
                status != null && !status.isBlank() ? status : null);
    }

    @PostMapping("/enquiries")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    @Transactional
    public Map<String, Object> createEnquiry(@RequestBody Map<String, Object> req) {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        String customerName = Objects.toString(req.get("customerName"), "").trim();
        String productCode = Objects.toString(req.get("productCode"), "").trim();
        String reqSize = Objects.toString(req.get("requestedSize"), "").trim();
        BigDecimal reqQty = bd(req.get("requestedQty"));
        if (customerName.isEmpty() || productCode.isEmpty() || reqSize.isEmpty() || reqQty.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Customer Name, Product Code, Size and positive Quantity are required.");
        }

        List<Map<String, Object>> match = jdbc.queryForList("""
                SELECT p.id AS product_id, p.name AS product_name, pv.id AS variant_id
                FROM products p
                LEFT JOIN product_variants pv ON pv.product_id = p.id AND UPPER(pv.size_value) = UPPER(?)
                WHERE UPPER(p.code) = UPPER(?)
                LIMIT 1
                """, reqSize, productCode);
        if (match.isEmpty()) {
            throw new ApiExceptions.NotFoundException("Product code not found: " + productCode);
        }

        Long seq = jdbc.queryForObject("SELECT nextval('wholesale_enquiry_seq')", Long.class);
        String enqNo = "ENQ-" + (seq != null ? seq : System.currentTimeMillis() % 10000L);
        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO wholesale_enquiries (id, company_id, enquiry_no, customer_id, customer_name,
                    customer_mobile, product_id, product_code, product_name, variant_id, requested_size,
                    requested_qty, notes, status, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?)
                """,
                id, companyId, enqNo,
                req.get("customerId") != null && !String.valueOf(req.get("customerId")).isBlank()
                        ? UUID.fromString(String.valueOf(req.get("customerId"))) : null,
                customerName,
                Objects.toString(req.get("customerMobile"), null),
                match.get(0).get("product_id"),
                productCode.toUpperCase(Locale.ROOT),
                match.get(0).get("product_name"),
                match.get(0).get("variant_id"),
                reqSize, reqQty,
                Objects.toString(req.get("notes"), null),
                userId);

        audit.record("WHOLESALE_ENQUIRY_CREATED", "WHOLESALE_ENQUIRY", id,
                Map.of("enquiryNo", enqNo, "productCode", productCode, "size", reqSize, "qty", reqQty));
        return Map.of("id", id, "enquiryNo", enqNo);
    }

    @PostMapping("/enquiries/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_APPROVE + "') or hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    @Transactional
    public Map<String, Object> approveEnquiry(@PathVariable UUID id) {
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;
        Map<String, Object> enq = jdbc.queryForMap("SELECT * FROM wholesale_enquiries WHERE id = ? FOR UPDATE", id);
        UUID variantId = (UUID) enq.get("variant_id");
        BigDecimal reqQty = bd(enq.get("requested_qty"));

        BigDecimal avail = variantId == null ? BigDecimal.ZERO : jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0)
                FROM stock_balances WHERE variant_id = ? AND stock_status = 'SELLABLE'
                """, BigDecimal.class, variantId);
        if (avail == null || avail.compareTo(reqQty) < 0) {
            throw new ApiExceptions.ValidationException(
                    "Insufficient live stock: requested " + reqQty + ", available " + (avail == null ? 0 : avail));
        }

        jdbc.update("""
                UPDATE wholesale_enquiries
                SET status = 'APPROVED', reviewed_by = ?, reviewed_at = NOW(), updated_at = NOW()
                WHERE id = ?
                """, userId, id);
        audit.record("WHOLESALE_ENQUIRY_APPROVED", "WHOLESALE_ENQUIRY", id, Map.of("qty", reqQty));
        return Map.of("ok", true, "status", "APPROVED");
    }

    @PostMapping("/enquiries/{id}/reject")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_APPROVE + "') or hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    @Transactional
    public Map<String, Object> rejectEnquiry(@PathVariable UUID id) {
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;
        jdbc.update("""
                UPDATE wholesale_enquiries
                SET status = 'REJECTED', reviewed_by = ?, reviewed_at = NOW(), updated_at = NOW()
                WHERE id = ?
                """, userId, id);
        audit.record("WHOLESALE_ENQUIRY_REJECTED", "WHOLESALE_ENQUIRY", id, Map.of());
        return Map.of("ok", true, "status", "REJECTED");
    }

    @PostMapping("/enquiries/{id}/create-order")
    @PreAuthorize("hasAuthority('" + Permissions.SALES_ORDER_APPROVE + "') or hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    @Transactional
    public Map<String, Object> createOrderFromEnquiry(@PathVariable UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        Map<String, Object> enq = jdbc.queryForMap("SELECT * FROM wholesale_enquiries WHERE id = ? FOR UPDATE", id);
        String currentStatus = Objects.toString(enq.get("status"), "");
        if ("CONVERTED".equals(currentStatus) || "REJECTED".equals(currentStatus)) {
            throw new ApiExceptions.ValidationException("Enquiry is already " + currentStatus + ".");
        }

        UUID variantId = (UUID) enq.get("variant_id");
        if (variantId == null) {
            throw new ApiExceptions.ValidationException("No matching product variant/size found for this enquiry.");
        }
        BigDecimal reqQty = bd(enq.get("requested_qty"));

        UUID customerId = (UUID) enq.get("customer_id");
        if (customerId == null && enq.get("customer_mobile") != null) {
            List<UUID> custIds = jdbc.queryForList(
                    "SELECT id FROM customers WHERE company_id = ? AND mobile = ? LIMIT 1",
                    UUID.class, companyId, enq.get("customer_mobile"));
            if (!custIds.isEmpty()) customerId = custIds.get(0);
        }
        if (customerId == null) {
            throw new ApiExceptions.ValidationException("Please link a registered wholesale customer (with matching mobile) before creating an order.");
        }

        List<Map<String, Object>> balances = jdbc.queryForList("""
                SELECT id, warehouse_id, on_hand_qty, reserved_qty
                FROM stock_balances
                WHERE variant_id = ? AND stock_status = 'SELLABLE' AND (on_hand_qty - reserved_qty) > 0
                ORDER BY (on_hand_qty - reserved_qty) DESC
                FOR UPDATE
                """, variantId);

        BigDecimal totalAvail = BigDecimal.ZERO;
        for (Map<String, Object> b : balances) {
            totalAvail = totalAvail.add(bd(b.get("on_hand_qty")).subtract(bd(b.get("reserved_qty"))));
        }
        if (totalAvail.compareTo(reqQty) < 0) {
            throw new ApiExceptions.ValidationException(
                    "Insufficient live stock to create order: requested " + reqQty + ", available " + totalAvail);
        }

        UUID warehouseId = (UUID) balances.get(0).get("warehouse_id");
        BigDecimal remainingToReserve = reqQty;
        for (Map<String, Object> b : balances) {
            if (remainingToReserve.signum() <= 0) break;
            BigDecimal rowAvail = bd(b.get("on_hand_qty")).subtract(bd(b.get("reserved_qty")));
            if (rowAvail.signum() <= 0) continue;
            BigDecimal alloc = remainingToReserve.min(rowAvail);
            jdbc.update("UPDATE stock_balances SET reserved_qty = reserved_qty + ?, updated_at = NOW() WHERE id = ?",
                    alloc, b.get("id"));
            remainingToReserve = remainingToReserve.subtract(alloc);
        }

        Map<String, Object> variant = jdbc.queryForMap("""
                SELECT pv.sku, pv.size_value, pv.color_name, COALESCE(pv.selling_price, 0) AS unit_price
                FROM product_variants pv WHERE pv.id = ?
                """, variantId);
        BigDecimal unitPrice = bd(variant.get("unit_price"));
        BigDecimal lineTotal = unitPrice.multiply(reqQty);

        UUID orderId = UUID.randomUUID();
        String orderNo = "WO-ENQ-" + (System.currentTimeMillis() % 1000000L);
        jdbc.update("""
                INSERT INTO wholesale_sales_orders (id, company_id, order_no, customer_id, warehouse_id,
                    status, delivery_notes, subtotal, grand_total, confirmed_by, confirmed_at, created_by)
                VALUES (?, ?, ?, ?, ?, 'RESERVED', ?, ?, ?, ?, NOW(), ?)
                """,
                orderId, companyId, orderNo, customerId, warehouseId,
                "Converted from enquiry " + enq.get("enquiry_no"),
                lineTotal, lineTotal, userId, userId);

        jdbc.update("""
                INSERT INTO wholesale_sales_order_items (id, order_id, line_no, variant_id, sku, product_name,
                    size_value, color_name, qty, unit_price, price_source, taxable_value, line_total, reserved_qty)
                VALUES (?, ?, 1, ?, ?, ?, ?, ?, ?, ?, 'ENQUIRY_CONVERT', ?, ?, ?)
                """,
                UUID.randomUUID(), orderId, variantId,
                Objects.toString(variant.get("sku"), Objects.toString(enq.get("product_code"), "")),
                Objects.toString(enq.get("product_name"), ""),
                Objects.toString(variant.get("size_value"), Objects.toString(enq.get("requested_size"), "")),
                variant.get("color_name"),
                reqQty, unitPrice, lineTotal, lineTotal, reqQty);

        jdbc.update("""
                UPDATE wholesale_enquiries
                SET status = 'CONVERTED', sales_order_id = ?, reviewed_by = ?, reviewed_at = NOW(), updated_at = NOW()
                WHERE id = ?
                """, orderId, userId, id);

        audit.record("WHOLESALE_ENQUIRY_CONVERTED_TO_ORDER", "WHOLESALE_ENQUIRY", id,
                Map.of("orderId", orderId, "orderNo", orderNo, "qty", reqQty));
        return Map.of("ok", true, "status", "CONVERTED", "orderId", orderId, "orderNo", orderNo);
    }

    private static BigDecimal bd(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal b) return b;
        return new BigDecimal(val.toString());
    }
}
