package com.mcollection.erp.accounting;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/** Verified marketplace settlement recording (Phase 6 coordination). */
@RestController
@RequestMapping("/api/v1/accounting/marketplace-settlements")
public class SettlementController {

    private final MarketplaceSettlementService settlements;

    public SettlementController(MarketplaceSettlementService settlements) {
        this.settlements = settlements;
    }

    public record SettlementRequest(String settlementRef, String channel, String docDate,
                                    String gross, String commission, String gatewayFee,
                                    String net, String notes) {}

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.JOURNAL_POST + "')")
    public Map<String, Object> record(@RequestBody SettlementRequest req) {
        return settlements.record(req.settlementRef(), req.channel(),
                req.docDate() == null ? null : LocalDate.parse(req.docDate()),
                new BigDecimal(req.gross()), new BigDecimal(req.commission()),
                new BigDecimal(req.gatewayFee()), new BigDecimal(req.net()), req.notes());
    }
}
