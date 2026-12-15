package com.mcollection.erp.costing;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/costing")
public class CostingController {

    private final CostingService service;

    public CostingController(CostingService service) {
        this.service = service;
    }

    @GetMapping("/variants/{variantId}")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public Map<String, Object> variantCost(@PathVariable UUID variantId) {
        return service.variantCost(variantId);
    }

    @GetMapping("/variants/{variantId}/history")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public PageResponse<VariantCostHistory> history(@PathVariable UUID variantId,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(service.history(variantId, page, size), h -> h);
    }

    @GetMapping("/valuation")
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_COST_VIEW + "')")
    public Map<String, Object> valuation() {
        List<Map<String, Object>> rows = service.valuation();
        Map<String, Object> summary = service.valuationSummary();
        return Map.of("summary", summary, "rows", rows);
    }
}
