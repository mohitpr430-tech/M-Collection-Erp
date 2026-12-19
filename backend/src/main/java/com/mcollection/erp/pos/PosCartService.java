package com.mcollection.erp.pos;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Server-side cart lifecycle. Carts NEVER touch stock — stock is validated
 * (live availability check) when items are added and again at checkout.
 * Hold/resume = ACTIVE ⇄ HELD status transitions; abandoned/held bills never
 * deduct anything.
 */
@Service
public class PosCartService {

    private final PosCartRepository carts;
    private final PosQueryService queries;
    private final CompanyRepository companies;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AuditService audit;

    public PosCartService(PosCartRepository carts, PosQueryService queries,
                          CompanyRepository companies, JdbcTemplate jdbc, AuditService audit) {
        this.carts = carts;
        this.queries = queries;
        this.companies = companies;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    // ------------------------------------------------------------------ CRUD

    @Transactional
    public PosDtos.CartView create(PosDtos.CartUpsertRequest req) {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.requireUser();
        UUID warehouseId = req.warehouseId() != null ? req.warehouseId() : defaultWarehouse(companyId);
        validateWarehouse(companyId, warehouseId);

        PosCart cart = new PosCart();
        cart.setCompanyId(companyId);
        cart.setCashierId(actor.userId());
        cart.setWarehouseId(warehouseId);
        cart.setTerminalId(req.terminalId());
        cart.setShiftId(req.shiftId());
        applyHeader(cart, req);
        cart.setItems(toItemsJson(req.items(), warehouseId));
        cart = carts.save(cart);
        audit.record("POS_CART_CREATED", "POS_CART", cart.getId(), Map.of("items", itemCount(cart)));
        return view(cart.getId());
    }

    @Transactional
    public PosDtos.CartView update(UUID id, Long version, PosDtos.CartUpsertRequest req) {
        PosCart cart = requireEditable(id);
        if (version != null && cart.getVersion() != version) {
            throw new ApiExceptions.ConflictException("Cart was modified by someone else — reload");
        }
        if (req.warehouseId() != null) {
            validateWarehouse(cart.getCompanyId(), req.warehouseId());
            cart.setWarehouseId(req.warehouseId());
        }
        if (req.terminalId() != null) cart.setTerminalId(req.terminalId());
        if (req.shiftId() != null) cart.setShiftId(req.shiftId());
        applyHeader(cart, req);
        cart.setItems(toItemsJson(req.items(), cart.getWarehouseId()));
        cart = carts.save(cart);
        return view(cart.getId());
    }

    @Transactional
    public PosDtos.CartView hold(UUID id) {
        SecurityUtils.requirePermission(Permissions.POS_HOLD_SALE);
        PosCart cart = requireEditable(id);
        cart.setStatus(PosCart.ST_HELD);
        carts.save(cart);
        audit.record("POS_CART_HELD", "POS_CART", cart.getId(), Map.of("items", itemCount(cart)));
        return view(id);
    }

    @Transactional
    public PosDtos.CartView resume(UUID id) {
        SecurityUtils.requirePermission(Permissions.POS_RESUME_SALE);
        PosCart cart = requireCart(id);
        if (!PosCart.ST_HELD.equals(cart.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Only HELD bills can be resumed (current: " + cart.getStatus() + ")");
        }
        cart.setStatus(PosCart.ST_ACTIVE);
        carts.save(cart);
        audit.record("POS_CART_RESUMED", "POS_CART", cart.getId(), Map.of("items", itemCount(cart)));
        return view(id);
    }

    @Transactional
    public void cancel(UUID id) {
        PosCart cart = requireEditable(id);
        cart.setStatus(PosCart.ST_CANCELLED);
        carts.save(cart);
        audit.record("POS_CART_CANCELLED", "POS_CART", cart.getId(), Map.of("items", itemCount(cart)));
    }

    /** Held bills of the current cashier (resume list). */
    public List<PosDtos.CartView> held() {
        UUID companyId = companies.requirePrimary().getId();
        var actor = SecurityUtils.requireUser();
        return carts.findByCompanyIdAndCashierIdAndStatusOrderByUpdatedAtDesc(companyId, actor.userId(), PosCart.ST_HELD)
                .stream().map(c -> view(c.getId())).toList();
    }

    // ------------------------------------------------------------------ reads

    public PosCart requireCart(UUID id) {
        UUID companyId = companies.requirePrimary().getId();
        return carts.findByIdAndCompanyId(id, companyId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Cart not found"));
    }

    private PosCart requireEditable(UUID id) {
        PosCart cart = requireCart(id);
        if (!PosCart.ST_ACTIVE.equals(cart.getStatus())) {
            throw new ApiExceptions.ValidationException(
                    "Cart is " + cart.getStatus() + " and can no longer be edited");
        }
        return cart;
    }

    public PosDtos.CartView view(UUID id) {
        PosCart cart = requireCart(id);
        List<PosDtos.CartItemView> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (JsonNode n : parseItems(cart.getItems())) {
            UUID variantId = UUID.fromString(n.path("variantId").asText());
            Map<String, Object> info = queries.variantHead(variantId);
            BigDecimal qty = n.path("qty").decimalValue();
            BigDecimal unitPrice = decOr(n.path("unitPrice"), BigDecimal.ZERO);
            BigDecimal discountPercent = decOr(n.path("discountPercent"), BigDecimal.ZERO);
            BigDecimal effective = TaxMath.priceAfterDiscount(unitPrice, discountPercent);
            total = total.add(effective.multiply(qty).setScale(4, java.math.RoundingMode.HALF_UP));
            UUID approvedBy = n.path("discountApprovedBy").isMissingNode() || n.path("discountApprovedBy").isNull()
                    ? null : UUID.fromString(n.path("discountApprovedBy").asText());
            items.add(new PosDtos.CartItemView(variantId,
                    (String) info.get("sku"), (String) info.get("product_name"),
                    (String) info.get("size_value"), (String) info.get("color_name"),
                    qty, unitPrice, n.path("priceOverridden").asBoolean(false),
                    discountPercent, approvedBy,
                    decOr(n.path("taxRatePercent"), BigDecimal.ZERO),
                    n.path("hsn").isMissingNode() ? null : n.path("hsn").asText(null)));
        }
        BigDecimal grand = TaxMath.grandTotal(total, cart.getInvoiceDiscountAmount());
        return new PosDtos.CartView(cart.getId(), cart.getStatus(), cart.getCashierId(),
                cart.getWarehouseId(), cart.getTerminalId(), cart.getShiftId(),
                cart.getCustomerName(), cart.getCustomerMobile(), cart.getCustomerGstin(),
                cart.getCustomerState(), cart.getInvoiceDiscountPercent(),
                cart.getInvoiceDiscountAmount(), cart.getNotes(), cart.getVersion(), items, grand);
    }

    // -------------------------------------------------------------- internals

    private void applyHeader(PosCart cart, PosDtos.CartUpsertRequest req) {
        if (req.customerName() != null) cart.setCustomerName(req.customerName());
        if (req.customerMobile() != null) cart.setCustomerMobile(req.customerMobile());
        if (req.customerGstin() != null) cart.setCustomerGstin(req.customerGstin().trim().toUpperCase());
        if (req.customerState() != null) cart.setCustomerState(req.customerState().trim().toUpperCase());
        if (req.salesChannel() != null && !req.salesChannel().isBlank()) cart.setSalesChannel(req.salesChannel().trim().toUpperCase());
        if (req.customerAddress() != null) cart.setCustomerAddress(req.customerAddress());
        if (req.customerCity() != null) cart.setCustomerCity(req.customerCity());
        if (req.customerVillage() != null) cart.setCustomerVillage(req.customerVillage());
        if (req.customerPincode() != null) cart.setCustomerPincode(req.customerPincode());
        if (req.dueDate() != null && !req.dueDate().isBlank()) cart.setDueDate(java.time.LocalDate.parse(req.dueDate()));
        if (req.invoiceDiscountPercent() != null) {
            if (req.invoiceDiscountPercent().signum() < 0
                    || req.invoiceDiscountPercent().compareTo(new BigDecimal("100")) > 0) {
                throw new ApiExceptions.ValidationException("Invoice discount % must be between 0 and 100");
            }
            cart.setInvoiceDiscountPercent(req.invoiceDiscountPercent());
        }
        if (req.invoiceDiscountAmount() != null) {
            if (req.invoiceDiscountAmount().signum() < 0) {
                throw new ApiExceptions.ValidationException("Invoice discount cannot be negative");
            }
            cart.setInvoiceDiscountAmount(req.invoiceDiscountAmount());
        }
        if (req.notes() != null) cart.setNotes(req.notes());
    }

    /**
     * Items JSONB: validates quantity (positive, ≤2dp), product active state,
     * live stock availability, price overrides and discount limits. Discount
     * above the cashier limit requires POS_APPROVE_DISCOUNT and records the
     * approver on the item.
     */
    private String toItemsJson(List<PosDtos.CartItemRequest> reqItems, UUID warehouseId) {
        ArrayNode arr = mapper.createArrayNode();
        if (reqItems != null) {
            UUID companyId = companies.requirePrimary().getId();
            for (PosDtos.CartItemRequest r : reqItems) {
                if (r.qty() == null || r.qty().signum() <= 0) {
                    throw new ApiExceptions.ValidationException("Item quantity must be positive");
                }
                if (r.qty().stripTrailingZeros().scale() > 2) {
                    throw new ApiExceptions.ValidationException("Quantity supports at most 2 decimal places");
                }
                Map<String, Object> info = queries.variantHead(r.variantId());
                if (!"ACTIVE".equals(info.get("product_status"))) {
                    throw new ApiExceptions.ValidationException(
                            "Product is not active for sale: " + info.get("product_name"));
                }
                BigDecimal available = queries.availableQty(r.variantId(), warehouseId);
                if (available.compareTo(r.qty()) < 0) {
                    throw new ApiExceptions.ValidationException(
                            "Insufficient stock for " + info.get("sku") + " — available " + available +
                            ", requested " + r.qty());
                }
                ObjectNode n = arr.addObject();
                n.put("variantId", r.variantId().toString());
                n.put("qty", r.qty());
                BigDecimal master = (BigDecimal) info.get("selling_price");
                boolean overridden = r.unitPrice() != null && r.unitPrice().compareTo(master) != 0;
                if (r.unitPrice() != null) {
                    if (r.unitPrice().signum() < 0) {
                        throw new ApiExceptions.ValidationException("Unit price cannot be negative");
                    }
                    if (overridden) {
                        SecurityUtils.requirePermission(Permissions.POS_APPLY_DISCOUNT); // audited manual override
                    }
                    n.put("unitPrice", r.unitPrice());
                } else {
                    n.put("unitPrice", master);
                }
                n.put("priceOverridden", overridden);
                BigDecimal disc = r.discountPercent() == null ? BigDecimal.ZERO : r.discountPercent();
                if (disc.signum() < 0 || disc.compareTo(new BigDecimal("100")) > 0) {
                    throw new ApiExceptions.ValidationException("Discount % must be between 0 and 100");
                }
                if (disc.signum() > 0) {
                    SecurityUtils.requirePermission(Permissions.POS_APPLY_DISCOUNT);
                    PosSettings cfg = queries.requireSettings(companyId);
                    if (disc.compareTo(cfg.getCashierDiscountPercentLimit()) > 0) {
                        // above the cashier limit — an approver must be acting (manager screens)
                        SecurityUtils.requirePermission(Permissions.POS_APPROVE_DISCOUNT);
                        var actor = SecurityUtils.requireUser();
                        n.put("discountApprovedBy", actor.userId().toString());
                    }
                }
                n.put("discountPercent", disc);
                if (r.taxRatePercent() != null) {
                    if (r.taxRatePercent().signum() < 0 || r.taxRatePercent().compareTo(new BigDecimal("28")) > 0) {
                        throw new ApiExceptions.ValidationException("Tax rate must be between 0 and 28");
                    }
                    n.put("taxRatePercent", r.taxRatePercent());
                }
                if (r.hsn() != null && !r.hsn().isBlank()) n.put("hsn", r.hsn().trim());
            }
        }
        return arr.toString();
    }

    /** Jackson 3: read a decimal node with a fallback (missing/null → default). */
    private static java.math.BigDecimal decOr(JsonNode n, java.math.BigDecimal def) {
        return n == null || n.isMissingNode() || n.isNull() || !n.isNumber() ? def : n.decimalValue();
    }

    private JsonNode parseItems(String json) {
        try {
            return mapper.readTree(json == null || json.isBlank() ? "[]" : json);
        } catch (Exception e) {
            throw new IllegalStateException("Corrupt cart items JSON", e);
        }
    }

    /** Items parsed for checkout (Phase 4 checkout re-validates everything again). */
    public List<PosDtos.CartItemRequest> parseItemsForCheckout(String json) {
        List<PosDtos.CartItemRequest> out = new ArrayList<>();
        for (JsonNode n : parseItems(json)) {
            out.add(new PosDtos.CartItemRequest(
                    UUID.fromString(n.path("variantId").asText()),
                    n.path("qty").decimalValue(),
                    n.path("unitPrice").isMissingNode() ? null : n.path("unitPrice").decimalValue(),
                    n.path("discountPercent").isMissingNode() ? null : n.path("discountPercent").decimalValue(),
                    n.path("discountApprovedBy").isMissingNode() || n.path("discountApprovedBy").isNull()
                            ? null : n.path("discountApprovedBy").asText(),
                    n.path("taxRatePercent").isMissingNode() ? null : n.path("taxRatePercent").decimalValue(),
                    n.path("hsn").isMissingNode() ? null : n.path("hsn").asText(null)));
        }
        return out;
    }

    private int itemCount(PosCart cart) {
        return parseItems(cart.getItems()).size();
    }

    private void validateWarehouse(UUID companyId, UUID warehouseId) {
        Integer ok = jdbc.queryForObject(
                "SELECT COUNT(*) FROM warehouses WHERE id = ?::uuid AND company_id = ?::uuid AND status = 'ACTIVE'",
                Integer.class, warehouseId, companyId);
        if (ok == null || ok == 0) {
            throw new ApiExceptions.ValidationException("Warehouse not found or inactive");
        }
    }

    private UUID defaultWarehouse(UUID companyId) {
        List<UUID> ids = jdbc.query("""
                SELECT id::text FROM warehouses WHERE company_id = ?::uuid AND status = 'ACTIVE'
                ORDER BY CASE WHEN code = 'WH01' THEN 0 ELSE 1 END, code LIMIT 1
                """, (rs, i) -> UUID.fromString(rs.getString("id")), companyId);
        if (ids.isEmpty()) {
            throw new ApiExceptions.ValidationException("No active warehouse");
        }
        return ids.get(0);
    }
}
