package com.mcollection.erp.wholesale;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.regex.Pattern;

/** B2B customer master: validation, lifecycle, credit config, salesperson history. */
@Service
public class CustomerService {

    private static final Pattern MOBILE = Pattern.compile("^[0-9+\\-\\s]{8,20}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final CustomerRepository customers;
    private final CustomerCategoryRepository categories;
    private final SalespersonAssignmentRepository assignments;
    private final CustomerCreditApprovalRepository creditApprovals;
    private final CreditService credit;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public CustomerService(CustomerRepository customers, CustomerCategoryRepository categories,
                           SalespersonAssignmentRepository assignments,
                           CustomerCreditApprovalRepository creditApprovals, CreditService credit,
                           CompanyRepository companies, AuditService audit, JdbcTemplate jdbc) {
        this.customers = customers;
        this.categories = categories;
        this.assignments = assignments;
        this.creditApprovals = creditApprovals;
        this.credit = credit;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------- validation

    private void validateContact(String mobile, String altMobile, String email) {
        if (mobile == null || !MOBILE.matcher(mobile).matches()) {
            throw new ApiExceptions.ValidationException("A valid mobile number is required");
        }
        if (altMobile != null && !altMobile.isBlank() && !MOBILE.matcher(altMobile).matches()) {
            throw new ApiExceptions.ValidationException("Alternate mobile format is invalid");
        }
        if (email != null && !email.isBlank() && !EMAIL.matcher(email).matches()) {
            throw new ApiExceptions.ValidationException("Email format is invalid");
        }
    }

    private void ensureSalesperson(UUID salespersonId) {
        if (salespersonId == null) return;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?::uuid", Integer.class, salespersonId);
        if (n == null || n == 0) throw new ApiExceptions.ValidationException("Salesperson user not found");
    }

    private void ensureCategory(UUID categoryId) {
        if (categories.findByIdAndCompanyId(categoryId, companies.requirePrimary().getId()).isEmpty()) {
            throw new ApiExceptions.ValidationException("Customer category not found");
        }
    }

    // ----------------------------------------------------------------- CRUD

    @Transactional
    public WholesaleDtos.CustomerView create(WholesaleDtos.CustomerUpsertRequest req) {
        SecurityUtils.requirePermission(Permissions.CUSTOMER_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (req.code() == null || req.code().isBlank() || req.businessName() == null || req.businessName().isBlank()) {
            throw new ApiExceptions.ValidationException("Customer code and business name are required");
        }
        validateContact(req.mobile(), req.altMobile(), req.email());
        if (req.categoryId() == null) throw new ApiExceptions.ValidationException("Customer category is required");
        ensureCategory(req.categoryId());
        ensureSalesperson(req.salespersonId());
        Integer dup = jdbc.queryForObject(
                "SELECT COUNT(*) FROM customers WHERE company_id = ?::uuid AND upper(code) = upper(?)",
                Integer.class, companyId, req.code().trim());
        if (dup != null && dup > 0) {
            throw new ApiExceptions.ConflictException("Customer code already exists");
        }
        if (req.gstin() != null && !req.gstin().isBlank()) {
            Integer gstinDup = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM customers WHERE company_id = ?::uuid AND upper(gstin) = upper(?)",
                    Integer.class, companyId, req.gstin().trim());
            if (gstinDup != null && gstinDup > 0) {
                throw new ApiExceptions.ConflictException("Another customer already uses this GSTIN");
            }
        }
        Customer c = new Customer();
        c.setCompanyId(companyId);
        c.setCode(req.code().trim().toUpperCase());
        applyProfile(c, req, true);
        c.setCreatedBy(SecurityUtils.requireUser().userId());
        c = customers.save(c);
        if (req.salespersonId() != null) {
            recordAssignment(c.getId(), req.salespersonId());
        }
        audit.record("CUSTOMER_CREATED", "CUSTOMER", c.getId(),
                Map.of("code", c.getCode(), "businessName", c.getBusinessName(),
                        "creditLimit", c.getCreditLimit(), "creditStatus", c.getCreditStatus()));
        return view(c.getId());
    }

    @Transactional
    public WholesaleDtos.CustomerView update(UUID id, WholesaleDtos.CustomerUpsertRequest req) {
        SecurityUtils.requirePermission(Permissions.CUSTOMER_EDIT);
        Customer c = require(id);
        validateContact(req.mobile(), req.altMobile(), req.email());
        ensureCategory(req.categoryId());
        ensureSalesperson(req.salespersonId());
        if (req.gstin() != null && !req.gstin().isBlank()) {
            Integer gstinDup = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM customers WHERE company_id = ?::uuid AND upper(gstin) = upper(?) AND id <> ?::uuid",
                    Integer.class, c.getCompanyId(), req.gstin().trim(), id);
            if (gstinDup != null && gstinDup > 0) {
                throw new ApiExceptions.ConflictException("Another customer already uses this GSTIN");
            }
        }
        Map<String, Object> before = Map.of("businessName", c.getBusinessName(),
                "status", c.getStatus(), "creditLimit", c.getCreditLimit(),
                "creditStatus", c.getCreditStatus(), "salespersonId", String.valueOf(c.getSalespersonId()));
        applyProfile(c, req, false);
        if (!"ACTIVE".equals(c.getStatus()) && req.salespersonId() != null
                && !req.salespersonId().equals(c.getSalespersonId())) {
            recordAssignment(id, req.salespersonId());
        } else if (req.salespersonId() != null && !req.salespersonId().equals(c.getSalespersonId())) {
            recordAssignment(id, req.salespersonId());
        }
        c = customers.save(c);
        audit.record("CUSTOMER_UPDATED", "CUSTOMER", id, Map.of("before", before,
                "after", Map.of("businessName", c.getBusinessName(), "status", c.getStatus(),
                        "creditLimit", c.getCreditLimit(), "creditStatus", c.getCreditStatus(),
                        "salespersonId", String.valueOf(c.getSalespersonId()))));
        return view(id);
    }

    private void applyProfile(Customer c, WholesaleDtos.CustomerUpsertRequest req, boolean create) {
        c.setBusinessName(req.businessName().trim());
        c.setContactPerson(req.contactPerson());
        c.setMobile(req.mobile().trim());
        c.setAltMobile(req.altMobile());
        c.setEmail(req.email());
        c.setBillingAddress(req.billingAddress());
        c.setShippingAddress(req.shippingAddress() != null && !req.shippingAddress().isBlank()
                ? req.shippingAddress() : req.billingAddress());
        c.setState(req.state() == null ? null : req.state().trim().toUpperCase());
        c.setCity(req.city());
        c.setPincode(req.pincode());
        c.setGstin(req.gstin());
        c.setPan(req.pan());
        c.setBusinessType(req.businessType());
        c.setCategoryId(req.categoryId());
        c.setPaymentTerms(req.paymentTerms());
        c.setInternalNotes(req.internalNotes());
        if (req.defaultPriceListId() != null) c.setDefaultPriceListId(req.defaultPriceListId());
        if (req.creditLimit() != null) {
            if (req.creditLimit().signum() < 0) {
                throw new ApiExceptions.ValidationException("Credit limit cannot be negative");
            }
            c.setCreditLimit(req.creditLimit());
        }
        if (req.creditPeriodDays() != null) {
            if (req.creditPeriodDays() < 0 || req.creditPeriodDays() > 365) {
                throw new ApiExceptions.ValidationException("Credit period must be 0-365 days");
            }
            c.setCreditPeriodDays(req.creditPeriodDays());
        }
        if (req.creditStatus() != null) {
            if (!List.of(Customer.CR_NOT_ENABLED, Customer.CR_ACTIVE, Customer.CR_ON_HOLD,
                    Customer.CR_SUSPENDED, Customer.CR_BLOCKED).contains(req.creditStatus())) {
                throw new ApiExceptions.ValidationException("Invalid credit status");
            }
            c.setCreditStatus(req.creditStatus());
            if (!Customer.CR_ACTIVE.equals(req.creditStatus()) && req.creditLimit() != null
                    && req.creditLimit().signum() == 0) {
                // enabling credit requires a positive limit
                if (!Customer.CR_NOT_ENABLED.equals(req.creditStatus())) {
                    throw new ApiExceptions.ValidationException("Enable credit with a credit limit above zero");
                }
            }
        }
        if (req.status() != null) {
            SecurityUtils.requirePermission(Permissions.CUSTOMER_BLOCK); // lifecycle changes are restricted
            if (!List.of(Customer.ST_ACTIVE, Customer.ST_INACTIVE, Customer.ST_ON_HOLD,
                    Customer.ST_BLOCKED).contains(req.status())) {
                throw new ApiExceptions.ValidationException("Invalid customer status");
            }
            c.setStatus(req.status());
        }
        if (req.salespersonId() != null) c.setSalespersonId(req.salespersonId());
    }

    /** Credit configuration update — permission-gated, audited, approval-recorded. */
    @Transactional
    public WholesaleDtos.CustomerView updateCredit(UUID id, WholesaleDtos.CreditUpdateRequest req) {
        SecurityUtils.requirePermission(Permissions.CREDIT_LIMIT_EDIT);
        Customer c = customers.lockById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));
        if (!c.getCompanyId().equals(companies.requirePrimary().getId())) {
            throw new ApiExceptions.NotFoundException("Customer not found");
        }
        BigDecimal beforeLimit = c.getCreditLimit();
        String beforeStatus = c.getCreditStatus();
        if (req.creditLimit() != null) {
            if (req.creditLimit().signum() < 0) {
                throw new ApiExceptions.ValidationException("Credit limit cannot be negative");
            }
            c.setCreditLimit(req.creditLimit());
        }
        if (req.creditPeriodDays() != null) {
            if (req.creditPeriodDays() < 0 || req.creditPeriodDays() > 365) {
                throw new ApiExceptions.ValidationException("Credit period must be 0-365 days");
            }
            c.setCreditPeriodDays(req.creditPeriodDays());
        }
        if (req.creditStatus() != null) {
            if (!List.of(Customer.CR_NOT_ENABLED, Customer.CR_ACTIVE, Customer.CR_ON_HOLD,
                    Customer.CR_SUSPENDED, Customer.CR_BLOCKED).contains(req.creditStatus())) {
                throw new ApiExceptions.ValidationException("Invalid credit status");
            }
            c.setCreditStatus(req.creditStatus());
        }
        if (req.paymentTerms() != null) c.setPaymentTerms(req.paymentTerms());
        customers.save(c);
        audit.record("CREDIT_LIMIT_CHANGED", "CUSTOMER", id,
                Map.of("before", Map.of("limit", beforeLimit, "status", beforeStatus),
                        "after", Map.of("limit", c.getCreditLimit(), "status", c.getCreditStatus())));
        // every credit config change is also an approval record (finance trail)
        creditApprovals.save(approval(c, null, "LIMIT_CHANGE",
                c.getCreditLimit().subtract(beforeLimit).abs(),
                "Credit config changed: limit " + beforeLimit + " → " + c.getCreditLimit()
                        + ", status " + beforeStatus + " → " + c.getCreditStatus()));
        return view(id);
    }

    /** Approve a credit exception for a pending order (CREDIT_OVERRIDE_APPROVE). */
    @Transactional
    public WholesaleDtos.CustomerView approveException(UUID customerId, UUID orderId, String reason) {
        SecurityUtils.requirePermission(Permissions.CREDIT_OVERRIDE_APPROVE);
        Customer c = require(customerId);
        if (reason == null || reason.isBlank()) {
            throw new ApiExceptions.ValidationException("An approval reason is required");
        }
        var actor = SecurityUtils.requireUser();
        creditApprovals.save(approval(c, orderId, "ORDER_EXCEPTION", BigDecimal.ZERO, reason));
        audit.record("CREDIT_EXCEPTION_APPROVED", "CUSTOMER", customerId,
                Map.of("orderId", String.valueOf(orderId), "reason", reason,
                        "approvedBy", actor.userId().toString()));
        return view(customerId);
    }

    private CustomerCreditApproval approval(Customer c, UUID orderId, String type, BigDecimal amount, String reason) {
        CustomerCreditApproval a = new CustomerCreditApproval();
        a.setCompanyId(c.getCompanyId());
        a.setCustomerId(c.getId());
        a.setOrderId(orderId);
        a.setType(type);
        a.setAmount(amount == null ? BigDecimal.ZERO : amount);
        a.setReason(reason);
        a.setApprovedBy(SecurityUtils.requireUser().userId());
        return a;
    }

    private void recordAssignment(UUID customerId, UUID salespersonId) {
        // close the open assignment, then open a new one
        for (SalespersonAssignment open : assignments.findByCustomerIdAndAssignedToIsNull(customerId)) {
            open.setAssignedTo(OffsetDateTime.now());
            assignments.save(open);
        }
        SalespersonAssignment a = new SalespersonAssignment();
        a.setCompanyId(companies.requirePrimary().getId());
        a.setCustomerId(customerId);
        a.setSalespersonId(salespersonId);
        a.setAssignedBy(SecurityUtils.requireUser().userId());
        assignments.save(a);
        audit.record("SALESPERSON_ASSIGNED", "CUSTOMER", customerId,
                Map.of("salespersonId", salespersonId.toString()));
    }

    // ------------------------------------------------------------------ reads

    public Customer require(UUID id) {
        return customers.findByIdAndCompanyId(id, companies.requirePrimary().getId())
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Customer not found"));
    }

    public Page<Customer> search(String status, UUID categoryId, UUID salespersonId, String q, int page, int size) {
        return customers.search(companies.requirePrimary().getId(),
                status == null || status.isBlank() ? null : status, categoryId, salespersonId,
                q == null || q.isBlank() ? null : q, PageRequest.of(page, Math.min(size, 100)));
    }

    public WholesaleDtos.CustomerView view(UUID id) {
        Customer c = require(id);
        String categoryName = jdbc.queryForObject(
                "SELECT name FROM customer_categories WHERE id = ?", String.class, c.getCategoryId());
        String salespersonName = c.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, c.getSalespersonId());
        String priceListCode = c.getDefaultPriceListId() == null ? null : jdbc.queryForObject(
                "SELECT code FROM wholesale_price_lists WHERE id = ?", String.class, c.getDefaultPriceListId());
        return new WholesaleDtos.CustomerView(c.getId(), c.getCode(), c.getBusinessName(),
                c.getContactPerson(), c.getMobile(), c.getAltMobile(), c.getEmail(),
                c.getBillingAddress(), c.getShippingAddress(), c.getState(), c.getCity(), c.getPincode(),
                c.getGstin(), c.getPan(), c.getBusinessType(), c.getCategoryId(), categoryName,
                c.getSalespersonId(), salespersonName, c.getCreditLimit(), c.getCreditPeriodDays(),
                c.getCreditStatus(), c.getPaymentTerms(), c.getDefaultPriceListId(), priceListCode,
                c.getStatus(), c.getInternalNotes(), c.getVersion());
    }

    public WholesaleDtos.CustomerListRow toRow(Customer c) {
        String categoryName = jdbc.queryForObject(
                "SELECT name FROM customer_categories WHERE id = ?", String.class, c.getCategoryId());
        String salespersonName = c.getSalespersonId() == null ? null : jdbc.queryForObject(
                "SELECT full_name FROM users WHERE id = ?", String.class, c.getSalespersonId());
        return new WholesaleDtos.CustomerListRow(c.getId(), c.getCode(), c.getBusinessName(), c.getMobile(),
                categoryName, c.getStatus(), c.getCreditStatus(), c.getCreditLimit(), salespersonName);
    }

    /** Credit view — caller decides permission; exposure computed live. */
    @Transactional(readOnly = true)
    public WholesaleDtos.CreditView creditView(UUID customerId) {
        Customer c = require(customerId);
        CreditService.Exposure e = credit.compute(customerId);
        List<WholesaleDtos.CreditApprovalView> approvals = new ArrayList<>();
        for (CustomerCreditApproval a : creditApprovals.findByCustomerIdOrderByApprovedAtDesc(customerId)) {
            String byName = jdbc.queryForObject("SELECT full_name FROM users WHERE id = ?",
                    String.class, a.getApprovedBy());
            approvals.add(new WholesaleDtos.CreditApprovalView(a.getId(), a.getType(), a.getAmount(),
                    a.getReason(), byName, a.getApprovedAt().toString(), a.getOrderId()));
        }
        return new WholesaleDtos.CreditView(c.getId(), c.getCode(), c.getBusinessName(),
                c.getCreditLimit(), c.getCreditPeriodDays(), c.getCreditStatus(),
                e.invoiceOutstanding(), e.committedOrderExposure(), e.totalExposure(),
                CreditMath.availableCredit(c.getCreditLimit(), e.totalExposure()),
                e.overdueAmount(), e.unallocatedAdvances(), e.lastPaymentDate(),
                e.oldestOutstandingInvoice(), e.oldestOutstandingDueDate(), c.getVersion(), approvals);
    }

    public List<WholesaleDtos.CustomerCategoryView> categories() {
        return categories.findByCompanyIdOrderByNameAsc(companies.requirePrimary().getId()).stream()
                .map(x -> new WholesaleDtos.CustomerCategoryView(x.getId(), x.getCode(), x.getName(),
                        x.getDescription(), x.isDefault()))
                .toList();
    }

    @Transactional
    public WholesaleDtos.CustomerCategoryView createCategory(WholesaleDtos.CategoryCreateRequest req) {
        SecurityUtils.requirePermission(Permissions.CUSTOMER_CREATE);
        UUID companyId = companies.requirePrimary().getId();
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Category code and name are required");
        }
        Integer dup = jdbc.queryForObject(
                "SELECT COUNT(*) FROM customer_categories WHERE company_id = ?::uuid AND upper(code) = upper(?)",
                Integer.class, companyId, req.code().trim());
        if (dup != null && dup > 0) {
            throw new ApiExceptions.ConflictException("Category code already exists");
        }
        CustomerCategory cat = new CustomerCategory();
        cat.setCompanyId(companyId);
        cat.setCode(req.code().trim().toUpperCase());
        cat.setName(req.name().trim());
        cat.setDescription(req.description());
        cat = categories.save(cat);
        return new WholesaleDtos.CustomerCategoryView(cat.getId(), cat.getCode(), cat.getName(),
                cat.getDescription(), cat.isDefault());
    }
}
