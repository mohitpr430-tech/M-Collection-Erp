package com.mcollection.erp.integrations;

import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.pos.PosQueryService;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Channel-specific pricing (rules OVER the master — the ERP master price is
 * never modified by syncs). Resolution: active rule in its window; fixed price
 * wins; discount_percent applies to the master. Clamped to min/max; never negative.
 */
@Service
public class ChannelPricingService {

    private final ChannelPriceRuleRepository rules;
    private final ChannelService channels;
    private final PosQueryService posQueries;
    private final CompanyRepository companies;
    private final AuditService audit;

    public ChannelPricingService(ChannelPriceRuleRepository rules, ChannelService channels,
                                 PosQueryService posQueries, CompanyRepository companies,
                                 AuditService audit) {
        this.rules = rules;
        this.channels = channels;
        this.posQueries = posQueries;
        this.companies = companies;
        this.audit = audit;
    }

    @Transactional
    public IntegrationsDtos.PriceRuleView upsert(UUID channelId, IntegrationsDtos.PriceRuleUpsert req) {
        SecurityUtils.requirePermission(Permissions.INTEGRATION_PRICE_SYNC);
        SalesChannel channel = channels.require(channelId);
        if (req.variantId() == null) {
            throw new ApiExceptions.ValidationException("variantId is required");
        }
        if (req.price() == null || req.price().signum() < 0) {
            throw new ApiExceptions.ValidationException("Channel price must be zero or positive");
        }
        if (req.effectiveFrom() == null) {
            throw new ApiExceptions.ValidationException("effectiveFrom is required");
        }
        if (req.effectiveTo() != null && req.effectiveTo().isBefore(req.effectiveFrom())) {
            throw new ApiExceptions.ValidationException("effectiveTo cannot be before effectiveFrom");
        }
        if (req.minPrice() != null && req.minPrice().signum() >= 0
                && req.price().compareTo(req.minPrice()) < 0) {
            throw new ApiExceptions.ValidationException("Price below the configured minimum selling price");
        }
        if (req.maxPrice() != null && req.price().compareTo(req.maxPrice()) > 0) {
            throw new ApiExceptions.ValidationException("Price above the configured maximum selling price");
        }
        ChannelPriceRule r = rules.findByChannelIdOrderByEffectiveFromDesc(channel.getId()).stream()
                .filter(x -> x.getVariantId().equals(req.variantId()))
                .filter(x -> x.getEffectiveFrom().equals(req.effectiveFrom()))
                .findFirst().orElseGet(ChannelPriceRule::new);
        boolean isNew = r.getId() == null;
        r.setCompanyId(channel.getCompanyId());
        r.setChannelId(channel.getId());
        r.setVariantId(req.variantId());
        r.setPrice(req.price());
        r.setMinPrice(req.minPrice());
        r.setMaxPrice(req.maxPrice());
        r.setDiscountPercent(req.discountPercent());
        r.setEffectiveFrom(req.effectiveFrom());
        r.setEffectiveTo(req.effectiveTo());
        r.setTaxInclusive(Boolean.TRUE.equals(req.taxInclusive()));
        r.setStatus(req.status() == null ? "ACTIVE" : req.status());
        if (isNew) r.setCreatedBy(SecurityUtils.requireUser().userId());
        r = rules.save(r);
        Map<String, Object> head = posQueries.variantHead(req.variantId());
        audit.record("CHANNEL_PRICE_RULE_SET", "CHANNEL_PRICE_RULE", r.getId(),
                Map.of("channel", channel.getCode(), "sku", String.valueOf(head.get("sku")),
                        "price", r.getPrice(), "master", String.valueOf(head.get("selling_price"))));
        return view(r.getId());
    }

    public IntegrationsDtos.PriceRuleView view(UUID id) {
        ChannelPriceRule r = rules.findById(id)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Price rule not found"));
        return view(r);
    }

    private IntegrationsDtos.PriceRuleView view(ChannelPriceRule r) {
        Map<String, Object> head = posQueries.variantHead(r.getVariantId());
        return new IntegrationsDtos.PriceRuleView(r.getId(), r.getChannelId(), r.getVariantId(),
                (String) head.get("sku"), (String) head.get("product_name"),
                r.getPrice(), r.getMinPrice(), r.getMaxPrice(), r.getDiscountPercent(),
                r.getEffectiveFrom(), r.getEffectiveTo(), r.getTaxInclusive(), r.getStatus());
    }

    public List<IntegrationsDtos.PriceRuleView> listFor(UUID channelId) {
        List<IntegrationsDtos.PriceRuleView> out = new ArrayList<>();
        for (ChannelPriceRule r : rules.findByChannelIdOrderByEffectiveFromDesc(channelId)) {
            out.add(view(r));
        }
        return out;
    }

    /**
     * Resolve the channel selling price for a variant: active rule (fixed or
     * discount off master) inside its window; master fallback. Source is returned.
     */
    @Transactional(readOnly = true)
    public IntegrationsDtos.PriceResolveView resolve(UUID channelId, UUID variantId) {
        SalesChannel channel = channels.require(channelId);
        Map<String, Object> head = posQueries.variantHead(variantId);
        BigDecimal master = (BigDecimal) head.get("selling_price");
        LocalDate today = LocalDate.now(IstClock.IST);
        for (ChannelPriceRule r : rules.findByVariantIdAndStatus(variantId, "ACTIVE")) {
            if (!r.getChannelId().equals(channel.getId())) continue;
            if (today.isBefore(r.getEffectiveFrom())) continue;
            if (r.getEffectiveTo() != null && today.isAfter(r.getEffectiveTo())) continue;
            BigDecimal price = r.getDiscountPercent() != null
                    ? master.multiply(BigDecimal.ONE.subtract(
                            r.getDiscountPercent().divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP)))
                        .setScale(4, RoundingMode.HALF_UP)
                    : r.getPrice();
            if (price.signum() < 0) price = BigDecimal.ZERO;
            if (r.getMinPrice() != null && price.compareTo(r.getMinPrice()) < 0) price = r.getMinPrice();
            if (r.getMaxPrice() != null && price.compareTo(r.getMaxPrice()) > 0) price = r.getMaxPrice();
            return new IntegrationsDtos.PriceResolveView(variantId, (String) head.get("sku"),
                    price, "CHANNEL_RULE:" + channel.getCode());
        }
        return new IntegrationsDtos.PriceResolveView(variantId, (String) head.get("sku"),
                master.setScale(4, RoundingMode.HALF_UP), "MASTER");
    }
}
