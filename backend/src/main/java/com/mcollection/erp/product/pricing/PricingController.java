package com.mcollection.erp.product.pricing;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pricing use-cases. Selling prices require PRICE_UPDATE; cost data is
 * permission-gated with COST_VIEW and is zero until Phase 3 postings begin.
 */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Pricing & Cost")
@SecurityRequirement(name = "bearerAuth")
public class PricingController {

    public record PriceHistoryView(String id, String variantId, BigDecimal oldPrice, BigDecimal newPrice,
                                   String currency, String reason, String changedBy, OffsetDateTime changedAt) {}

    public record CostView(String variantId, BigDecimal avgCost, BigDecimal lastCost,
                           BigDecimal totalReceivedQty, BigDecimal totalReceivedValue, String currency,
                           String note) {}

    public record UpdatePriceRequest(@NotNull @DecimalMin(value = "0.0") BigDecimal newPrice,
                                     @Size(max = 300) String reason) {}

    private final ProductVariantRepository variants;
    private final VariantPriceHistoryRepository priceHistory;
    private final VariantCostStateRepository costStates;
    private final AuditService audit;

    public PricingController(ProductVariantRepository variants, VariantPriceHistoryRepository priceHistory,
                             VariantCostStateRepository costStates, AuditService audit) {
        this.variants = variants;
        this.priceHistory = priceHistory;
        this.costStates = costStates;
        this.audit = audit;
    }

    @PutMapping("/variants/{id}/price")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_UPDATE + "')")
    @Transactional
    public VariantDtosPriceResponse updatePrice(@PathVariable UUID id, @Valid @RequestBody UpdatePriceRequest request) {
        ProductVariant variant = variants.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        BigDecimal oldPrice = variant.getSellingPrice();
        variant.setSellingPrice(request.newPrice());
        variants.save(variant);
        var principal = SecurityUtils.requireUser();
        VariantPriceHistory ph = new VariantPriceHistory();
        ph.setVariantId(id);
        ph.setOldPrice(oldPrice);
        ph.setNewPrice(request.newPrice());
        ph.setCurrency(variant.getCurrency());
        ph.setReason(request.reason());
        ph.setChangedBy(principal.userId());
        priceHistory.save(ph);
        audit.record("VARIANT_PRICE_CHANGED", "PRODUCT_VARIANT", id,
                Map.of("oldPrice", String.valueOf(oldPrice), "newPrice", request.newPrice()));
        return new VariantDtosPriceResponse(id.toString(), request.newPrice(), variant.getCurrency());
    }

    public record VariantDtosPriceResponse(String variantId, BigDecimal sellingPrice, String currency) {}

    @GetMapping("/variants/{id}/price-history")
    @PreAuthorize("hasAuthority('" + Permissions.PRICE_HISTORY_VIEW + "')")
    public List<PriceHistoryView> priceHistory(@PathVariable UUID id,
                                               @RequestParam(defaultValue = "50") int limit) {
        return priceHistory.findByVariantIdOrderByChangedAtDesc(id).stream()
                .limit(Math.min(Math.max(limit, 1), 200))
                .map(ph -> new PriceHistoryView(ph.getId().toString(), ph.getVariantId().toString(),
                        ph.getOldPrice(), ph.getNewPrice(), ph.getCurrency(), ph.getReason(),
                        ph.getChangedBy() != null ? ph.getChangedBy().toString() : null, ph.getChangedAt()))
                .toList();
    }

    @GetMapping("/variants/{id}/cost")
    @PreAuthorize("hasAuthority('" + Permissions.COST_VIEW + "')")
    public CostView cost(@PathVariable UUID id) {
        variants.findById(id).orElseThrow(() -> new ApiExceptions.NotFoundException("Variant not found"));
        var state = costStates.findById(id).orElse(null);
        if (state == null) {
            return new CostView(id.toString(), BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, "INR",
                    "No cost postings yet — moving weighted-average postings begin with Phase 3 purchase receipts.");
        }
        return new CostView(id.toString(), state.getAvgCost(), state.getLastCost(),
                state.getTotalReceivedQty(), state.getTotalReceivedValue(), state.getCurrency(),
                "Live WAC state; postings begin in Phase 3.");
    }
}
