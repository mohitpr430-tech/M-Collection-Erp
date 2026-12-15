package com.mcollection.erp.inventory;

import com.mcollection.erp.identity.Permissions;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@Tag(name = "Stock Counts")
@RequestMapping("/api/v1/stock-counts")
public class StockCountController {

    private final StockCountService service;
    private final StockCountSessionRepository sessions;
    private final StockCountLineRepository countLines;
    private final JdbcTemplate jdbc;

    public StockCountController(StockCountService service, StockCountSessionRepository sessions,
                                StockCountLineRepository countLines, JdbcTemplate jdbc) {
        this.service = service;
        this.sessions = sessions;
        this.countLines = countLines;
        this.jdbc = jdbc;
    }

    public record CountView(String id, String countNo, String warehouseId, String locationId, String scope,
                            String status, String note, String createdBy, String submittedAt, String approvedAt,
                            List<Map<String, Object>> lines, Long version) {}

    @Operation(summary = "Create a stock count session (FULL / LOCATION / VARIANT_LIST) with system-qty snapshot")
    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_STOCK_COUNT + "')")
    public ResponseEntity<CountView> create(@RequestBody StockCountService.CreateCountRequest req) {
        return ResponseEntity.status(201).body(toView(service.create(req)));
    }

    @Operation(summary = "List stock count sessions")
    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public Page<CountView> list(@RequestParam(required = false) String status,
                                @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "20") int size) {
        Page<StockCountSession> p = (status == null || status.isBlank())
                ? sessions.findAll(PageRequest.of(page, size))
                : sessions.findByCompanyIdAndStatusOrderByCreatedAtDescIdDesc(companyId(), status, PageRequest.of(page, size));
        return p.map(this::toView);
    }

    @Operation(summary = "Count session details with lines")
    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_VIEW + "')")
    public CountView get(@PathVariable UUID id) {
        return toView(sessions.findById(id)
                .orElseThrow(() -> new com.mcollection.erp.shared.api.ApiExceptions.NotFoundException("Stock count session not found")));
    }

    @Operation(summary = "Record a counted quantity (mobile-assisted barcode counting included)")
    @PostMapping("/{id}/entries")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_STOCK_COUNT + "')")
    public ResponseEntity<Map<String, Object>> entry(@PathVariable UUID id,
                                                     @RequestBody StockCountService.EntryRequest req) {
        StockCountLine line = service.saveEntry(id, req);
        return ResponseEntity.status(201).body(Map.of(
                "lineId", line.getId().toString(),
                "systemQty", line.getSystemQty(),
                "countedQty", line.getCountedQty(),
                "varianceQty", line.getVarianceQty()));
    }

    @Operation(summary = "Submit the count for review")
    @PostMapping("/{id}/submit")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_STOCK_COUNT + "')")
    public CountView submit(@PathVariable UUID id) {
        return toView(service.submit(id));
    }

    @Operation(summary = "Approve the count")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_STOCK_COUNT_APPROVE + "')")
    public CountView approve(@PathVariable UUID id) {
        return toView(service.approve(id));
    }

    @Operation(summary = "Post approved variances to inventory (STOCK_COUNT_VARIANCE movements)")
    @PostMapping("/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_STOCK_COUNT_APPROVE + "')")
    public CountView post(@PathVariable UUID id) {
        return toView(service.post(id));
    }

    private UUID companyId() {
        var p = com.mcollection.erp.identity.security.SecurityUtils.requireUser();
        return p.companyId() != null ? p.companyId()
                : jdbc.queryForObject("SELECT id FROM companies LIMIT 1", UUID.class);
    }

    private CountView toView(StockCountSession s) {
        return new CountView(s.getId().toString(), s.getCountNo(), s.getWarehouseId().toString(),
                s.getLocationId() != null ? s.getLocationId().toString() : null, s.getScope(), s.getStatus(),
                s.getNote(), s.getCreatedBy().toString(),
                s.getSubmittedAt() != null ? s.getSubmittedAt().toString() : null,
                s.getApprovedAt() != null ? s.getApprovedAt().toString() : null,
                countLines.findBySessionIdOrderByIdAsc(s.getId()).stream()
                        .<Map<String, Object>>map(l -> {
                            var m = new java.util.LinkedHashMap<String, Object>();
                            m.put("id", l.getId().toString());
                            m.put("variantId", l.getVariantId().toString());
                            m.put("locationId", l.getLocationId().toString());
                            m.put("stockStatus", l.getStockStatus());
                            m.put("systemQty", l.getSystemQty());
                            m.put("countedQty", l.getCountedQty());
                            m.put("varianceQty", l.getVarianceQty());
                            return m;
                        }).collect(Collectors.toList()),
                s.getVersion());
    }
}
