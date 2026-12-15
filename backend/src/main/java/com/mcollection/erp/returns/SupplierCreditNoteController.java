package com.mcollection.erp.returns;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/supplier-credit-notes")
public class SupplierCreditNoteController {

    private final PurchaseReturnService returns;
    private final JdbcTemplate jdbc;

    public SupplierCreditNoteController(PurchaseReturnService returns, JdbcTemplate jdbc) {
        this.returns = returns;
        this.jdbc = jdbc;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.PURCHASE_RETURN_VIEW + "')")
    public PageResponse<ReturnDtos.CreditNoteView> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SupplierCreditNote> p = returns.creditNotes(status, supplierId, page, size);
        return PageResponse.of(p, this::toView);
    }

    private ReturnDtos.CreditNoteView toView(SupplierCreditNote c) {
        String supplierName = jdbc.queryForObject(
                "SELECT name FROM suppliers WHERE id = ?", String.class, c.getSupplierId());
        String returnNo = c.getReturnId() == null ? null : jdbc.queryForObject(
                "SELECT return_no FROM purchase_returns WHERE id = ?", String.class, c.getReturnId());
        return new ReturnDtos.CreditNoteView(c.getId(), c.getCreditNoteNo(), c.getSupplierId(),
                supplierName, c.getReturnId(), returnNo, c.getAmount(), c.getStatus(),
                c.getIssueDate() == null ? null : c.getIssueDate().toString(), c.getNotes(),
                c.getVersion());
    }
}
