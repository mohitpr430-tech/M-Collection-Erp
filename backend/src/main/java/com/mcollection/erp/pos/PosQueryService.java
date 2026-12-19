package com.mcollection.erp.pos;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.barcode.BarcodeRegistry;
import com.mcollection.erp.product.barcode.BarcodeRegistryRepository;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.warehouse.WarehouseLocation;
import com.mcollection.erp.warehouse.WarehouseLocationRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POS read model + configuration: product/variant search with live stock,
 * barcode identify, terminals and typed settings. Read-only with respect to
 * product/inventory masters — POS never mutates them.
 */
@Service
public class PosQueryService {

    private final CompanyRepository companies;
    private final BarcodeRegistryRepository barcodes;
    private final ProductVariantRepository variants;
    private final PosSettingsRepository settings;
    private final PosTerminalRepository terminals;
    private final WarehouseLocationRepository locations;
    private final JdbcTemplate jdbc;

    public PosQueryService(CompanyRepository companies, BarcodeRegistryRepository barcodes,
                           ProductVariantRepository variants, PosSettingsRepository settings,
                           PosTerminalRepository terminals, WarehouseLocationRepository locations,
                           JdbcTemplate jdbc) {
        this.companies = companies;
        this.barcodes = barcodes;
        this.variants = variants;
        this.settings = settings;
        this.terminals = terminals;
        this.locations = locations;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------ search

    /** Fast counter search: prefix/contains on SKU, product name, article; live SELLABLE stock. */
    public List<PosDtos.ProductRow> searchProducts(UUID warehouseId, String q, UUID categoryId,
                                                   int limit) {
        UUID companyId = companies.requirePrimary().getId();
        String like = (q == null || q.isBlank()) ? null : "%" + q.trim().toLowerCase() + "%";
        int cap = Math.min(Math.max(limit, 1), 50);
        return jdbc.query("""
                SELECT pv.id::text AS variant_id, pv.sku, p.name AS product_name, p.article_no,
                       pv.size_value, pv.color_name, cat.name AS category_name,
                       pv.selling_price,
                       COALESCE(s.available, 0) AS available,
                       p.status AS product_status, p.main_image_id::text AS main_image_id
                FROM product_variants pv
                JOIN products p ON p.id = pv.product_id
                LEFT JOIN categories cat ON cat.id = p.category_id
                LEFT JOIN (
                    SELECT variant_id, SUM(on_hand_qty - reserved_qty) AS available
                    FROM stock_balances WHERE stock_status = 'SELLABLE' AND warehouse_id = ?
                    GROUP BY variant_id
                ) s ON s.variant_id = pv.id
                WHERE p.company_id = ?
                  AND pv.status = 'ACTIVE' AND p.status = 'ACTIVE'
                  AND (?::text IS NULL OR lower(pv.sku) LIKE ?::text OR lower(p.name) LIKE ?::text
                       OR lower(p.code) LIKE ?::text
                       OR lower(coalesce(p.model_name, '')) LIKE ?::text
                       OR lower(coalesce(p.article_no, '')) LIKE ?::text
                       OR lower(coalesce(pv.color_name, '')) LIKE ?::text)
                  AND (?::uuid IS NULL OR p.category_id = ?::uuid)
                ORDER BY p.name, pv.size_value
                LIMIT %d
                """.formatted(cap),
                (rs, i) -> new PosDtos.ProductRow(
                        UUID.fromString(rs.getString("variant_id")), rs.getString("sku"),
                        rs.getString("product_name"), rs.getString("article_no"),
                        rs.getString("size_value"), rs.getString("color_name"),
                        rs.getString("category_name"),
                        rs.getBigDecimal("selling_price") == null ? BigDecimal.ZERO : rs.getBigDecimal("selling_price"),
                        rs.getBigDecimal("available"), rs.getString("product_status"),
                        rs.getString("main_image_id") == null ? null : UUID.fromString(rs.getString("main_image_id"))),
                UUID.fromString(warehouseId.toString()), companyId, like, like, like, like, like, like, like, categoryId, categoryId);
    }

    /** Barcode identify — exact registry hit; inactive/unknown rejected with clear codes. */
    @Transactional(readOnly = true)
    public PosDtos.BarcodeView identify(String code, UUID warehouseId) {
        UUID companyId = companies.requirePrimary().getId();
        BarcodeRegistry entry = barcodes.findByCode(code)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Unknown barcode"));
        if (!entry.isActive() || entry.getRetiredAt() != null) {
            throw new ApiExceptions.ValidationException("Barcode is retired/inactive");
        }
        ProductVariant v = variants.findById(entry.getVariantId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found for barcode"));
        Map<String, Object> head = jdbc.queryForMap("""
                SELECT p.name AS product_name, p.article_no, p.status AS product_status
                FROM products p WHERE p.id = ? AND p.company_id = ?
                """, v.getProductId(), companyId);
        if (!"ACTIVE".equals(head.get("product_status"))) {
            throw new ApiExceptions.ValidationException("Product is not active for sale");
        }
        BigDecimal available = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ? AND stock_status = 'SELLABLE' AND warehouse_id = ?
                """, BigDecimal.class, v.getId(), warehouseId);
        return new PosDtos.BarcodeView(v.getId(), entry.getCode(), v.getSku(),
                (String) head.get("product_name"), (String) head.get("article_no"),
                v.getSizeValue(), v.getColorName(),
                v.getSellingPrice() == null ? BigDecimal.ZERO : v.getSellingPrice(),
                available, "ACTIVE",
                entry.getSymbology());
    }

    /** Available SELLABLE qty for one variant at one warehouse (cart + checkout validation). */
    public BigDecimal availableQty(UUID variantId, UUID warehouseId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ? AND stock_status = 'SELLABLE' AND warehouse_id = ?
                """, BigDecimal.class, variantId, warehouseId);
        return v == null ? BigDecimal.ZERO : v;
    }

    /** Product/variant head for a variant (cart display + validation). */
    public Map<String, Object> variantHead(UUID variantId) {
        return jdbc.queryForMap("""
                SELECT pv.sku, pv.size_value, pv.color_name, p.name AS product_name,
                       p.article_no, p.status AS product_status, pv.selling_price
                FROM product_variants pv JOIN products p ON p.id = pv.product_id
                WHERE pv.id = ?
                """, variantId);
    }

    /** Default restock location for returns: shelf with most SELLABLE of the variant, else first ACTIVE shelf. */
    public UUID returnLocation(UUID variantId, UUID warehouseId) {
        List<UUID> ids = jdbc.query("""
                SELECT sb.location_id FROM stock_balances sb
                JOIN warehouse_locations wl ON wl.id = sb.location_id
                WHERE sb.variant_id = ? AND sb.warehouse_id = ? AND sb.stock_status = 'SELLABLE'
                ORDER BY (sb.on_hand_qty - sb.reserved_qty) DESC, wl.code
                LIMIT 1
                """, (rs, i) -> UUID.fromString(rs.getString("location_id")), variantId, warehouseId);
        if (!ids.isEmpty()) return ids.get(0);
        List<WarehouseLocation> shelves = locations.findByWarehouseIdOrderBySortOrderAscCodeAsc(warehouseId);
        return shelves.stream()
                .filter(l -> List.of("SHELF", "BIN").contains(l.getLocationType()) && "ACTIVE".equals(l.getStatus()))
                .findFirst()
                .map(WarehouseLocation::getId)
                .orElseThrow(() -> new ApiExceptions.ValidationException("No active shelf in the sale warehouse"));
    }

    // ---------------------------------------------------------------- settings

    @Transactional
    public PosDtos.SettingsView updateSettings(PosDtos.SettingsUpdateRequest req) {
        UUID companyId = companies.requirePrimary().getId();
        PosSettings s = settings.findByCompanyId(companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("POS settings missing — run migrations"));
        if (req.defaultGstRatePercent() != null) {
            if (req.defaultGstRatePercent().signum() < 0 || req.defaultGstRatePercent().compareTo(new BigDecimal("28")) > 0) {
                throw new ApiExceptions.ValidationException("GST rate must be between 0 and 28");
            }
            s.setDefaultGstRatePercent(req.defaultGstRatePercent());
        }
        if (req.cashierDiscountPercentLimit() != null) {
            if (req.cashierDiscountPercentLimit().signum() < 0 || req.cashierDiscountPercentLimit().compareTo(new BigDecimal("100")) > 0) {
                throw new ApiExceptions.ValidationException("Discount limit must be between 0 and 100");
            }
            s.setCashierDiscountPercentLimit(req.cashierDiscountPercentLimit());
        }
        if (req.shiftVarianceApprovalLimit() != null) {
            if (req.shiftVarianceApprovalLimit().signum() < 0) {
                throw new ApiExceptions.ValidationException("Variance limit cannot be negative");
            }
            s.setShiftVarianceApprovalLimit(req.shiftVarianceApprovalLimit());
        }
        if (req.gstEnabled() != null) s.setGstEnabled(req.gstEnabled());
        if (req.pricesTaxInclusive() != null) s.setPricesTaxInclusive(req.pricesTaxInclusive());
        if (req.sellerState() != null) s.setSellerState(req.sellerState().trim().toUpperCase());
        if (req.returnPolicyText() != null) s.setReturnPolicyText(req.returnPolicyText());
        if (req.invoiceFooter() != null) s.setInvoiceFooter(req.invoiceFooter());
        s.setUpdatedBy(SecurityUtils.requireUser().userId());
        s = settings.save(s);
        return toSettingsView(s);
    }

    public PosDtos.SettingsView settingsView() {
        UUID companyId = companies.requirePrimary().getId();
        PosSettings s = settings.findByCompanyId(companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("POS settings missing — run migrations"));
        return toSettingsView(s);
    }

    public PosSettings requireSettings(UUID companyId) {
        return settings.findByCompanyId(companyId)
                .orElseThrow(() -> new ApiExceptions.ValidationException("POS settings missing — configure POS first"));
    }

    private PosDtos.SettingsView toSettingsView(PosSettings s) {
        return new PosDtos.SettingsView(s.getId(), s.isGstEnabled(), s.isPricesTaxInclusive(),
                s.getDefaultGstRatePercent(), s.getSellerState(), s.getCashierDiscountPercentLimit(),
                s.getShiftVarianceApprovalLimit(), s.getReturnPolicyText(), s.getInvoiceFooter(),
                s.getVersion());
    }

    // --------------------------------------------------------------- terminals

    public List<PosDtos.TerminalView> terminals() {
        UUID companyId = companies.requirePrimary().getId();
        List<PosDtos.TerminalView> out = new ArrayList<>();
        for (PosTerminal t : terminals.findByCompanyIdOrderByCodeAsc(companyId)) {
            String whCode = jdbc.queryForObject("SELECT code FROM warehouses WHERE id = ?",
                    String.class, t.getWarehouseId());
            out.add(new PosDtos.TerminalView(t.getId(), t.getCode(), t.getName(), t.getWarehouseId(),
                    whCode, t.getStatus()));
        }
        return out;
    }

    @Transactional
    public PosDtos.TerminalView createTerminal(PosDtos.TerminalCreateRequest req) {
        UUID companyId = companies.requirePrimary().getId();
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Terminal code and name are required");
        }
        Integer dup = jdbc.queryForObject(
                "SELECT COUNT(*) FROM pos_terminals WHERE company_id = ? AND upper(code) = upper(?)",
                Integer.class, companyId, req.code().trim());
        if (dup != null && dup > 0) {
            throw new ApiExceptions.ConflictException("Terminal code already exists");
        }
        Integer whOk = jdbc.queryForObject(
                "SELECT COUNT(*) FROM warehouses WHERE id = ? AND company_id = ? AND status = 'ACTIVE'",
                Integer.class, req.warehouseId(), companyId);
        if (whOk == null || whOk == 0) {
            throw new ApiExceptions.ValidationException("Warehouse not found or inactive");
        }
        PosTerminal t = new PosTerminal();
        t.setCompanyId(companyId);
        t.setCode(req.code().trim().toUpperCase());
        t.setName(req.name().trim());
        t.setWarehouseId(req.warehouseId());
        t = terminals.save(t);
        String whCode = jdbc.queryForObject("SELECT code FROM warehouses WHERE id = ?",
                String.class, t.getWarehouseId());
        return new PosDtos.TerminalView(t.getId(), t.getCode(), t.getName(), t.getWarehouseId(), whCode, t.getStatus());
    }
}
