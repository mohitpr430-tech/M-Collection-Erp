package com.mcollection.erp.accounting;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * Verified marketplace settlement recording (Phase 6 coordination). An
 * external order import NEVER posts revenue; settlements are recorded from
 * verified settlement data only: Bank Dr + fees Dr / Marketplace receivable Cr.
 */
@Service
public class MarketplaceSettlementService {

    private final AccountingEventService events;
    private final CompanyRepository companies;

    public MarketplaceSettlementService(AccountingEventService events, CompanyRepository companies) {
        this.events = events;
        this.companies = companies;
    }

    @Transactional
    public Map<String, Object> record(String settlementRef, String channel, LocalDate docDate,
                                      BigDecimal gross, BigDecimal commission, BigDecimal gatewayFee,
                                      BigDecimal net, String notes) {
        SecurityUtils.requirePermission(Permissions.JOURNAL_POST);
        if (settlementRef == null || settlementRef.isBlank()) {
            throw new ApiExceptions.ValidationException("settlementRef is required (traceability)");
        }
        if (gross.signum() <= 0 || commission.signum() < 0 || gatewayFee.signum() < 0
                || net.signum() <= 0) {
            throw new ApiExceptions.ValidationException("Settlement amounts must be positive (fees may be 0)");
        }
        UUID sourceId = UUID.nameUUIDFromBytes(("SETTLEMENT:" + settlementRef).getBytes(
                java.nio.charset.StandardCharsets.UTF_8));
        events.record("MARKETPLACE_SETTLEMENT", sourceId, "RECORDED",
                Map.of("settlementRef", settlementRef, "channel", String.valueOf(channel),
                        "docDate", (docDate == null ? LocalDate.now() : docDate).toString(),
                        "gross", gross.toPlainString(),
                        "commission", commission.toPlainString(),
                        "gatewayFee", gatewayFee.toPlainString(),
                        "net", net.toPlainString(),
                        "ref", settlementRef,
                        "narration", "Settlement " + settlementRef
                                + (channel == null ? "" : " (" + channel + ")")
                                + (notes == null ? "" : " — " + notes)));
        return Map.of("queued", true, "settlementRef", settlementRef,
                "note", "voucher is posted by the accounting outbox (drain or poller)");
    }
}
