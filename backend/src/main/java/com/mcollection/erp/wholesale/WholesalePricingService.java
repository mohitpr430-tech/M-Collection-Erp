package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wholesale pricing: price-list CRUD + assignments + the resolution engine.
 * Resolution order (PRICE-LIST-RULES.md):
 *   1. customer-assigned lists (priority DESC), 2. category-assigned lists,
 *   3. the company default wholesale list, 4. master selling-price fallback.
 * Only ACTIVE lists inside their effective window participate. Manual price
 * overrides on orders require PRICE_OVERRIDE and keep the original resolved
 * price in the audit trail.
 */
@Service
public class WholesalePricingService {

    private final WholesalePriceListRepository lists;
    private final WholesalePriceListItemRepository items;
    private final WholesalePriceListAssignmentRepository assignments;
    private final CustomerRepository customers;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public WholesalePricingService(WholesalePriceListRepository lists, WholesalePriceListItemRepository items,
                                   WholesalePriceListAssignmentRepository assignments,
                                   CustomerRepository customers, PosQueryService posQueries,
                                   CompanyRepository companies, AuditService audit, JdbcTemplate jdbc) {
        this.lists = lists;
        this.items = items;
        this.assignments = assignments;
        this.customers = customers;
        this.posQueries = posQueries;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------- CRUD

    @Transactional
    public WholesaleDtos.PriceListView create(WholesaleDtos.PriceListCreateRequest req) {
        SecurityUtils.requirePermission(Permissions.PRICE_LIST_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Price list code and name are required");
        }
        if (!List.of("RETAIL", "WHOLESALE", "DISTRIBUTOR", "DEALER", "SPECIAL", "PROMOTIONAL")
                .contains(req.listType())) {
            throw new ApiExceptions.ValidationException("Invalid price list type");
        }
        if (req.effectiveFrom() == null) {
            throw new ApiExceptions.ValidationException("effectiveFrom is required");
        }
        if (req.effectiveTo() != null && req.effectiveTo().isBefore(req.effectiveFrom())) {
            throw new ApiExceptions.ValidationException("effectiveTo cannot be before effectiveFrom");
        }
        Integer dup = jdbc.queryForObject(
                "SELECT COUNT(*) FROM wholesale_price_lists WHERE company_id = ?::uuid AND upper(code) = upper(?)",
                Integer.class, companyId, req.code().trim());
        if (dup != null && dup > 0) {
            throw new ApiExceptions.ConflictException("Price list code already exists");
        }
        WholesalePriceList pl = new WholesalePriceList();
        pl.setCompanyId(companyId);
        pl.setCode(req.code().trim().toUpperCase());
        pl.setName(req.name().trim());
        pl.setListType(req.listType());
        pl.setPriority(req.priority() == null ? 0 : req.priority());
        pl.setEffectiveFrom(req.effectiveFrom());
        pl.setEffectiveTo(req.effectiveTo());
        pl.setDefault(Boolean.TRUE.equals(req.isDefault()));
        if (pl.isDefault()) {
            clearDefaultList(companyId);
        }
        pl.setCreatedBy(SecurityUtils.requireUser().userId());
        pl = lists.save(pl);
        if (req.items() != null) {
            for (WholesaleDtos.PriceItemRequest item : req.items()) {
                addItem(pl.getId(), item);
            }
        }
        audit.record("PRICE_LIST_CREATED", "PRICE_LIST", pl.getId(),
                Map.of("code", pl.getCode(), "type", pl.getListType(), "isDefault", pl.isDefault()));
        return view(pl.getId());
    }

    @Transactional
    public WholesaleDtos.PriceListView updateDefaultFlag(UUID id, boolean isDefault) {
        SecurityUtils.requirePermission(Permissions.PRICE_LIST_EDIT);
        WholesalePriceList pl = require(id);
        pl.setDefault(isDefault);
        if (isDefault) clearDefaultList(pl.getCompanyId());
        pl = lists.save(pl);
        audit.record("PRICE_LIST_UPDATED", "PRICE_LIST", id, Map.of("isDefault", isDefault));
        return view(id);
    }

    private void clearDefaultList(UUID companyId) {
        jdbc.update("UPDATE wholesale_price_lists SET is_default = false WHERE company_id = ?::uuid AND is_default = true",
                companyId);
    }

    @Transactional
    public WholesaleDtos.PriceItemView addItem(UUID listId, WholesaleDtos.PriceItemRequest req) {
        SecurityUtils.requirePermission(Permissions.PRICE_LIST_EDIT);
        WholesalePriceList pl = require(listId);
        if (req.variantId() == null) {
            throw new ApiExceptions.ValidationException("variantId is required");
        }
        if (req.fixedPrice() == null && req.discountPercent() == null) {
            throw new ApiExceptions.ValidationException("Provide fixedPrice or discountPercent");
        }
        if (req.fixedPrice() != null && req.fixedPrice().signum() < 0) {
            throw new ApiExceptions.ValidationException("Price cannot be negative");
        }
        if (req.discountPercent() != null
                && (req.discountPercent().signum() < 0 || req.discountPercent().compareTo(new BigDecimal("100")) > 0)) {
            throw new ApiExceptions.ValidationException("Discount must be between 0 and 100");
        }
        BigDecimal minQty = req.minQty() == null || req.minQty().signum() <= 0 ? BigDecimal.ONE : req.minQty();
        Map<String, Object> head = posQueries.variantHead(req.variantId());
        WholesalePriceListItem li = new WholesalePriceListItem();
        li.setPriceListId(listId);
        li.setVariantId(req.variantId());
        li.setMinQty(minQty);
        li.setFixedPrice(req.fixedPrice());
        li.setDiscountPercent(req.discountPercent());
        li = items.save(li);
        audit.record("PRICE_LIST_ITEM_ADDED", "PRICE_LIST", listId,
                Map.of("sku", head.get("sku"), "minQty", minQty,
                        "fixedPrice", String.valueOf(req.fixedPrice()),
                        "discountPercent", String.valueOf(req.discountPercent())));
        return new WholesaleDtos.PriceItemView(li.getId(), li.getVariantId(),
                (String) head.get("sku"), (String) head.get("product_name"),
                li.getMinQty(), li.getFixedPrice(), li.getDiscountPercent());
    }

    @Transactional
    public WholesaleDtos.AssignmentView assign(WholesaleDtos.AssignmentRequest req) {
        SecurityUtils.requirePermission(Permissions.PRICE_LIST_EDIT);
        UUID companyId = companies.requirePrimary().getId();
        WholesalePriceList pl = require(req.priceListId());
        if (!"CUSTOMER".equals(req.scope()) && !"CATEGORY".equals(req.scope())) {
            throw new ApiExceptions.ValidationException("scope must be CUSTOMER or CATEGORY");
        }
        WholesalePriceListAssignment a = new WholesalePriceListAssignment();
        a.setCompanyId(companyId);
        a.setPriceListId(req.priceListId());
        a.setScope(req.scope());
        if ("CUSTOMER".equals(req.scope())) {
            Customer c = customers.findByIdAndCompanyId(req.customerId(), companyId)
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Customer not found"));
            a.setCustomerId(c.getId());
        } else {
            Integer ok = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM customer_categories WHERE id = ?::uuid AND company_id = ?::uuid",
                    Integer.class, req.categoryId(), companyId);
            if (ok == null || ok == 0) {
                throw new ApiExceptions.ValidationException("Customer category not found");
            }
            a.setCategoryId(req.categoryId());
        }
        a.setCreatedBy(SecurityUtils.requireUser().userId());
        a = assignments.save(a);
        audit.record("PRICE_LIST_ASSIGNED", "PRICE_LIST", req.priceListId(),
                Map.of("scope", req.scope(), "customerId", String.valueOf(req.customerId()),
                        "categoryId", String.valueOf(req.categoryId())));
        String listCode = pl.getCode();
        if ("CUSTOMER".equals(req.scope())) {
            String name = jdbc.queryForObject("SELECT business_name FROM customers WHERE id = ?",
                    String.class, req.customerId());
            return new WholesaleDtos.AssignmentView(a.getId(), req.priceListId(), listCode, req.scope(),
                    req.customerId(), name, null, null);
        }
        String name = jdbc.queryForObject("SELECT name FROM customer_categories WHERE id = ?",
                String.class, req.categoryId());
        return new WholesaleDtos.AssignmentView(a.getId(), req.priceListId(), listCode, req.scope(),
                null, null, req.categoryId(), name);
    }

    // ------------------------------------------------------------------- reads

    public WholesalePriceList require(UUID id) {
        return lists.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Price list not found"));
    }

    public List<WholesaleDtos.PriceListView> all() {
        return lists.findByCompanyIdOrderByPriorityDescCreatedAtDesc(companies.requirePrimary().getId())
                .stream().map(this::view).toList();
    }

    public WholesaleDtos.PriceListView view(UUID id) {
        WholesalePriceList pl = require(id);
        return view(pl);
    }

    private WholesaleDtos.PriceListView view(WholesalePriceList pl) {
        List<WholesaleDtos.PriceItemView> rows = new ArrayList<>();
        for (WholesalePriceListItem li : items.findByPriceListIdOrderByMinQtyAsc(pl.getId())) {
            Map<String, Object> head = posQueries.variantHead(li.getVariantId());
            rows.add(new WholesaleDtos.PriceItemView(li.getId(), li.getVariantId(),
                    (String) head.get("sku"), (String) head.get("product_name"),
                    li.getMinQty(), li.getFixedPrice(), li.getDiscountPercent()));
        }
        return new WholesaleDtos.PriceListView(pl.getId(), pl.getCode(), pl.getName(), pl.getListType(),
                pl.getPriority(), pl.getEffectiveFrom(), pl.getEffectiveTo(), pl.isDefault(),
                pl.getStatus(), pl.getVersion(), rows);
    }

    public List<WholesaleDtos.AssignmentView> assignmentsFor(UUID priceListId) {
        List<WholesaleDtos.AssignmentView> out = new ArrayList<>();
        for (WholesalePriceListAssignment a : assignments.findByPriceListId(priceListId)) {
            if ("CUSTOMER".equals(a.getScope())) {
                String name = jdbc.queryForObject("SELECT business_name FROM customers WHERE id = ?",
                        String.class, a.getCustomerId());
                out.add(new WholesaleDtos.AssignmentView(a.getId(), a.getPriceListId(),
                        require(a.getPriceListId()).getCode(), a.getScope(), a.getCustomerId(), name, null, null));
            } else {
                String name = jdbc.queryForObject("SELECT name FROM customer_categories WHERE id = ?",
                        String.class, a.getCategoryId());
                out.add(new WholesaleDtos.AssignmentView(a.getId(), a.getPriceListId(),
                        require(a.getPriceListId()).getCode(), a.getScope(), null, null, a.getCategoryId(), name));
            }
        }
        return out;
    }

    // --------------------------------------------------------------- resolution

    /** Candidates for one variant from all applicable lists (priority order). */
    public List<CreditMath.PriceCandidate> candidatesFor(UUID variantId, Customer customer, BigDecimal qty) {
        UUID companyId = companies.requirePrimary().getId();
        List<UUID> listIds = applicableListIds(customer, companyId);
        List<CreditMath.PriceCandidate> out = new ArrayList<>();
        for (UUID listId : listIds) {
            String listCode = jdbc.queryForObject(
                    "SELECT code FROM wholesale_price_lists WHERE id = ?", String.class, listId);
            for (WholesalePriceListItem li : items.findByPriceListIdAndVariantId(listId, variantId)) {
                out.add(new CreditMath.PriceCandidate(li.getMinQty(), li.getFixedPrice(),
                        li.getDiscountPercent(), listCode));
            }
        }
        return out;
    }

    /** Applicable list ids in priority order: customer-assigned → category-assigned → default. */
    private List<UUID> applicableListIds(Customer customer, UUID companyId) {
        LocalDate today = LocalDate.now(CreditService.IST);
        List<UUID> ids = new ArrayList<>();
        // customer-assigned lists first, highest priority first
        for (WholesalePriceListAssignment a : assignments.findByCustomerId(customer.getId())) {
            if (isActiveAndEffective(a.getPriceListId(), today)) ids.add(a.getPriceListId());
        }
        // then category-assigned
        for (WholesalePriceListAssignment a : assignments.findByCategoryId(customer.getCategoryId())) {
            if (isActiveAndEffective(a.getPriceListId(), today) && !ids.contains(a.getPriceListId())) {
                ids.add(a.getPriceListId());
            }
        }
        // then the company default wholesale list
        lists.findByCompanyIdAndIsDefaultTrueAndStatus(companyId, "ACTIVE")
                .filter(pl -> isEffective(pl, today))
                .ifPresent(pl -> { if (!ids.contains(pl.getId())) ids.add(pl.getId()); });
        return ids;
    }

    private boolean isActiveAndEffective(UUID listId, LocalDate today) {
        return lists.findById(listId).map(pl -> "ACTIVE".equals(pl.getStatus()) && isEffective(pl, today))
                .orElse(false);
    }

    private boolean isEffective(WholesalePriceList pl, LocalDate today) {
        if (today.isBefore(pl.getEffectiveFrom())) return false;
        return pl.getEffectiveTo() == null || !today.isAfter(pl.getEffectiveTo());
    }

    /** Resolve the unit price for one variant+qty for a customer (documented source). */
    @Transactional(readOnly = true)
    public WholesaleDtos.ResolvedPriceView resolve(UUID variantId, BigDecimal qty, UUID customerId) {
        Customer customer = requireCustomer(customerId);
        Map<String, Object> head = posQueries.variantHead(variantId);
        BigDecimal master = (BigDecimal) head.get("selling_price");
        CreditMath.ResolvedPrice r = CreditMath.resolvePrice(master, candidatesFor(variantId, customer, qty), qty);
        return new WholesaleDtos.ResolvedPriceView(variantId, (String) head.get("sku"), qty,
                r.unitPrice(), r.source());
    }

    public Customer requireCustomer(UUID customerId) {
        return customers.findByIdAndCompanyId(customerId, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.ValidationException("Customer not found"));
    }
}
