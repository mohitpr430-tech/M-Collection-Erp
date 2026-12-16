package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/accounting/assets")
public class FixedAssetController {

    private final FixedAssetService assets;

    public FixedAssetController(FixedAssetService assets) { this.assets = assets; }

    public record CreateRequest(String assetCode, String name, String category, UUID glAccountId,
                                String purchaseDate, String purchaseValue, String residualValue,
                                int usefulLifeMonths, String location) {}

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_CREATE + "')")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public FixedAsset create(@RequestBody CreateRequest req) {
        return assets.create(req.assetCode(), req.name(), req.category(), req.glAccountId(),
                LocalDate.parse(req.purchaseDate()), new BigDecimal(req.purchaseValue()),
                req.residualValue() == null ? BigDecimal.ZERO : new BigDecimal(req.residualValue()),
                req.usefulLifeMonths(), req.location());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public List<FixedAsset> list(@RequestParam(defaultValue = "ACTIVE") String status) {
        return assets.list(status);
    }

    @PostMapping("/{id}/schedule")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_CREATE + "')")
    public Map<String, Object> generateSchedule(@PathVariable UUID id) {
        return assets.generateSchedule(id);
    }

    @GetMapping("/{id}/schedule")
    @PreAuthorize("hasAuthority('" + Permissions.ACCOUNTING_VIEW + "')")
    public List<DepreciationSchedule> schedule(@PathVariable UUID id) {
        return assets.schedule(id);
    }

    public record PostDepreciationRequest(String periodStart) {}

    @PostMapping("/depreciation/post")
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> postDepreciation(@RequestBody PostDepreciationRequest req,
                                                @org.springframework.web.bind.annotation.RequestHeader(
                                                        value = "Idempotency-Key", required = false) String idemKey) {
        return assets.postDepreciation(LocalDate.parse(req.periodStart()), idemKey);
    }
}
