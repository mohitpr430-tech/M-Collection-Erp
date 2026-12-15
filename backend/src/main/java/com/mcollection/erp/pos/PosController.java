package com.mcollection.erp.pos;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.ApiExceptions;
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
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/pos")
public class PosController {

    private final PosQueryService queries;
    private final PosCartService carts;

    public PosController(PosQueryService queries, PosCartService carts) {
        this.queries = queries;
        this.carts = carts;
    }

    /** Fast counter product search with live SELLABLE stock for the warehouse. */
    @GetMapping("/products/search")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.ProductRow> searchProducts(
            @RequestParam UUID warehouseId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "30") int limit) {
        return queries.searchProducts(warehouseId, q, categoryId, limit);
    }

    /** Barcode identify — exact variant, price and stock; unknown → 404. */
    @GetMapping("/barcodes/{code}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.BarcodeView barcode(@PathVariable String code, @RequestParam UUID warehouseId) {
        return queries.identify(code, warehouseId);
    }

    // ----------------------------------------------------------------- carts

    @PostMapping("/carts")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_SALE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public PosDtos.CartView createCart(@RequestBody PosDtos.CartUpsertRequest req) {
        return carts.create(req);
    }

    @GetMapping("/carts/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.CartView getCart(@PathVariable UUID id) {
        return carts.view(id);
    }

    @PutMapping("/carts/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_SALE + "')")
    public PosDtos.CartView updateCart(@PathVariable UUID id, @RequestParam("v") Long version,
                                       @RequestBody PosDtos.CartUpsertRequest req) {
        return carts.update(id, version, req);
    }

    @PostMapping("/carts/{id}/hold")
    @PreAuthorize("hasAuthority('" + Permissions.POS_HOLD_SALE + "')")
    public PosDtos.CartView hold(@PathVariable UUID id) {
        return carts.hold(id);
    }

    @PostMapping("/carts/{id}/resume")
    @PreAuthorize("hasAuthority('" + Permissions.POS_RESUME_SALE + "')")
    public PosDtos.CartView resume(@PathVariable UUID id) {
        return carts.resume(id);
    }

    @PostMapping("/carts/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.POS_CREATE_SALE + "')")
    public java.util.Map<String, Object> cancelCart(@PathVariable UUID id) {
        carts.cancel(id);
        return java.util.Map.of("cancelled", true);
    }

    @GetMapping("/carts/held")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.CartView> held() {
        return carts.held();
    }

    // ------------------------------------------------------ settings + terminals

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public PosDtos.SettingsView settings() {
        return queries.settingsView();
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('" + Permissions.POS_MANAGE_SETTINGS + "')")
    public PosDtos.SettingsView updateSettings(@RequestBody PosDtos.SettingsUpdateRequest req) {
        return queries.updateSettings(req);
    }

    @GetMapping("/terminals")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.TerminalView> terminals() {
        return queries.terminals();
    }

    @PostMapping("/terminals")
    @PreAuthorize("hasAuthority('" + Permissions.POS_MANAGE_SETTINGS + "')")
    public PosDtos.TerminalView createTerminal(@RequestBody PosDtos.TerminalCreateRequest req) {
        return queries.createTerminal(req);
    }

    @GetMapping("/sessions")
    @PreAuthorize("hasAuthority('" + Permissions.POS_ACCESS + "')")
    public List<PosDtos.TerminalView> sessions() {
        // POS sessions are represented by terminals + open shifts (see /pos/shifts)
        return queries.terminals();
    }
}
