package com.mcollection.erp.wholesale;

import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Wholesale returns + credit notes. */
@RestController
@RequestMapping("/api/v1/wholesale")
public class WholesaleReturnController {

    private final WholesaleReturnService returns;
    private final WholesaleCreditNoteRepository creditNotes;
    private final WholesaleInvoiceRepository invoicesRepo;
    private final CustomerRepository customersRepo;
    private final CompanyRepository companies;

    public WholesaleReturnController(WholesaleReturnService returns,
                                     WholesaleCreditNoteRepository creditNotes,
                                     WholesaleInvoiceRepository invoicesRepo,
                                     CustomerRepository customersRepo,
                                     CompanyRepository companies) {
        this.returns = returns;
        this.creditNotes = creditNotes;
        this.invoicesRepo = invoicesRepo;
        this.customersRepo = customersRepo;
        this.companies = companies;
    }

    @PostMapping("/returns")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_RETURN_CREATE + "')")
    public WholesaleDtos.WReturnView create(@RequestParam UUID invoiceId,
                                            @RequestBody WholesaleDtos.WReturnCreateRequest req) {
        return returns.create(invoiceId, req);
    }

    @GetMapping("/returns")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public PageResponse<WholesaleDtos.WReturnListRow> list(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID invoiceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<WholesaleReturn> p = returns.search(status, invoiceId, page, size);
        return PageResponse.of(p, this::toRow);
    }

    @GetMapping("/returns/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public WholesaleDtos.WReturnView get(@PathVariable UUID id) {
        return returns.view(id);
    }

    @GetMapping("/returns/eligibility")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_RETURN_CREATE + "')")
    public List<WholesaleDtos.WReturnEligibilityRow> eligibility(@RequestParam UUID invoiceId) {
        return returns.eligibility(invoiceId);
    }

    @PostMapping("/returns/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_RETURN_APPROVE + "')")
    public WholesaleDtos.WReturnView approve(@PathVariable UUID id,
                                             @RequestBody(required = false) WholesaleDtos.WReturnApproveRequest req) {
        return returns.approve(id, req == null ? null : req.refundMethod(),
                req == null ? null : req.refundReference());
    }

    @PostMapping("/returns/{id}/post")
    @PreAuthorize("hasAuthority('" + Permissions.CREDIT_NOTE_CREATE + "')")
    public WholesaleDtos.WReturnView post(@PathVariable UUID id,
                                          @RequestHeader(value = "Idempotency-Key", required = false) String idemKey) {
        return returns.post(id, idemKey);
    }

    @GetMapping("/credit-notes")
    @PreAuthorize("hasAuthority('" + Permissions.WHOLESALE_ACCESS + "')")
    public List<WholesaleDtos.CreditNoteView> creditNotes() {
        List<WholesaleDtos.CreditNoteView> out = new ArrayList<>();
        for (WholesaleCreditNote cn : creditNotes.findByCompanyIdOrderByCreatedAtDesc(
                companies.requirePrimary().getId())) {
            out.add(returns.creditNoteView(cn));
        }
        return out;
    }

    private WholesaleDtos.WReturnListRow toRow(WholesaleReturn r) {
        String invoiceNo = invoicesRepo.findById(r.getInvoiceId())
                .map(WholesaleInvoice::getInvoiceNo).orElse("?");
        String customerName = customersRepo.findById(r.getCustomerId())
                .map(Customer::getBusinessName).orElse("?");
        return new WholesaleDtos.WReturnListRow(r.getId(), r.getReturnNo(), invoiceNo, customerName,
                r.getStatus(), r.getRefundAmount(), r.getCreatedAt().toString());
    }
}
