package com.mcollection.erp.wholesale;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Price lists, items, assignments and the resolution endpoint. */
@RestController
@RequestMapping("/api/v1/wholesale")
public class PriceListController {

    private final WholesalePricingService pricing;

    public PriceListController(WholesalePricingService pricing) {
        this.pricing = pricing;
    }

    @GetMapping("/price-lists")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_VIEW + "')")
    public List<WholesaleDtos.PriceListView> list() {
        return pricing.all();
    }

    @PostMapping("/price-lists")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_CREATE + "')")
    public WholesaleDtos.PriceListView create(@RequestBody WholesaleDtos.PriceListCreateRequest req) {        return pricing.create(req);
    }

    @GetMapping("/price-lists/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_VIEW + "')")
    public WholesaleDtos.PriceListView get(@PathVariable UUID id) {
        return pricing.view(id);
    }

    @PutMapping("/price-lists/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_EDIT + "')")
    public WholesaleDtos.PriceListView update(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        boolean isDefault = Boolean.TRUE.equals(body.get("isDefault"));
        return pricing.updateDefaultFlag(id, isDefault);
    }

    @PostMapping("/price-lists/{id}/items")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_EDIT + "')")
    public WholesaleDtos.PriceItemView addItem(@PathVariable UUID id,
                                               @RequestBody WholesaleDtos.PriceItemRequest req) {
        return pricing.addItem(id, req);
    }

    @PostMapping("/price-lists/{id}/assignments")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_EDIT + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public WholesaleDtos.AssignmentView assign(@PathVariable UUID id,
                                               @RequestBody WholesaleDtos.AssignmentRequest req) {
        return pricing.assign(new WholesaleDtos.AssignmentRequest(req.priceListId() != null
                ? req.priceListId() : id, req.scope(), req.customerId(), req.categoryId()));
    }

    @GetMapping("/price-lists/{id}/assignments")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_LIST_VIEW + "')")
    public List<WholesaleDtos.AssignmentView> assignments(@PathVariable UUID id) {
        pricing.require(id);
        return pricing.assignmentsFor(id);
    }

    /** Resolve the applicable price for one variant+qty for a customer. */
    @GetMapping("/price-resolve")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.ResolvedPriceView resolve(@RequestParam UUID variantId,
                                                   @RequestParam BigDecimal qty,
                                                   @RequestParam UUID customerId) {
        return pricing.resolve(variantId, qty, customerId);
    }
}
