package com.mcollection.erp.landedcost;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/landed-costs")
public class LandedCostController {

    private final LandedCostService service;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    public LandedCostController(LandedCostService service, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.service = service;
        this.jdbc = jdbc;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.LANDED_COST_VIEW + "')")
    public PageResponse<LandedCostDtos.ChargeListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID poId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<PurchaseCharge> p = service.search(status, poId, page, size);
        return PageResponse.of(p, this::toRow);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.LANDED_COST_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public LandedCostDtos.ChargeView create(@RequestBody LandedCostDtos.ChargeCreateRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.LANDED_COST_VIEW + "')")
    public LandedCostDtos.ChargeView get(@PathVariable UUID id) {
        return service.view(id);
    }

    @PostMapping("/{id}/allocate")
    @PreAuthorize("hasAuthority('" + Permissions.LANDED_COST_CREATE + "')")
    public LandedCostDtos.ChargeView allocate(@PathVariable UUID id,
                                              @RequestBody LandedCostDtos.AllocateRequest req) {
        return service.allocate(id, req);
    }

    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.LANDED_COST_APPROVE + "')")
    public LandedCostDtos.ChargeView post(
            @PathVariable UUID id,
            @org.springframework.web.bind.annotation.RequestHeader(
                    value = "Idempotency-Key", required = false) String idempotencyKey) {
        return service.post(id, idempotencyKey);
    }

    private LandedCostDtos.ChargeListRow toRow(PurchaseCharge c) {
        String poNumber = jdbc.queryForObject(
                "SELECT po_number FROM purchase_orders WHERE id = ?", String.class, c.getAppliesToPoId());
        return new LandedCostDtos.ChargeListRow(c.getId(), c.getChargeNo(), poNumber,
                c.getChargeType(), c.getAmount(), c.getStatus(), c.getAllocationMethod(),
                c.getChargeDate());
    }
}
