package com.mcollection.erp.wholesale;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Wholesale customers + credit endpoints. */
@RestController
@RequestMapping("/api/v1")
public class CustomerController {

    private final CustomerService customers;

    public CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping("/customers")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.CustomerListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID salespersonId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<Customer> p = customers.search(status, categoryId, salespersonId, q, page, size);
        return PageResponse.of(p, customers::toRow);
    }

    @PostMapping("/customers")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.CUSTOMER_CREATE + "')")
    public WholesaleDtos.CustomerView create(@RequestBody WholesaleDtos.CustomerUpsertRequest req) {        return customers.create(req);
    }

    @GetMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.CustomerView get(@PathVariable UUID id) {
        return customers.view(id);
    }

    @PutMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.CUSTOMER_EDIT + "')")
    public WholesaleDtos.CustomerView update(@PathVariable UUID id,
                                             @RequestBody WholesaleDtos.CustomerUpsertRequest req) {
        return customers.update(id, req);
    }

    @GetMapping("/customer-categories")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public List<WholesaleDtos.CustomerCategoryView> categories() {
        return customers.categories();
    }

    @PostMapping("/customer-categories")
    @PreAuthorize("hasAuthority('" + Permissions.CUSTOMER_CREATE + "')")
    public WholesaleDtos.CustomerCategoryView createCategory(@RequestBody WholesaleDtos.CategoryCreateRequest req) {
        return customers.createCategory(req);
    }

    @GetMapping("/customers/{id}/credit")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_VIEW + "')")
    public WholesaleDtos.CreditView credit(@PathVariable UUID id) {
        return customers.creditView(id);
    }

    @PutMapping("/customers/{id}/credit")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_LIMIT_EDIT + "')")
    public WholesaleDtos.CustomerView updateCredit(@PathVariable UUID id,
                                                   @RequestBody WholesaleDtos.CreditUpdateRequest req) {
        return customers.updateCredit(id, req);
    }

    @PostMapping("/customers/{id}/credit/approve")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_OVERRIDE_APPROVE + "')")
    public WholesaleDtos.CustomerView approveCreditException(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID orderId,
            @RequestBody Map<String, String> body) {
        return customers.approveException(id, orderId, body == null ? null : body.get("reason"));
    }
}
