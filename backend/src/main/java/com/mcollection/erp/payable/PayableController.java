package com.mcollection.erp.payable;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/supplier-invoices")
public class PayableController {

    private final PayableService service;
    private final JdbcTemplate jdbc;

    public PayableController(PayableService service, JdbcTemplate jdbc) {
        this.service = service;
        this.jdbc = jdbc;
    }

    public record CreateInvoiceRequest(java.util.UUID supplierId, String invoiceNo,
                                       String invoiceDate, String dueDate, java.util.UUID poId,
                                       java.util.UUID grnId, java.math.BigDecimal invoiceAmount,
                                       java.math.BigDecimal advanceAmount,
                                       java.math.BigDecimal creditNoteAmount,
                                       String paymentTerms, String notes,
                                       java.math.BigDecimal inputCgst, java.math.BigDecimal inputSgst,
                                       java.math.BigDecimal inputIgst) {}

    public record VoidRequest(String reason) {}

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BALANCE_VIEW + "')")
    public PageResponse<Map<String, Object>> list(
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID poId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SupplierInvoiceReference> p = service.search(supplierId, status, poId, page, size);
        return PageResponse.of(p, this::toMap);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody CreateInvoiceRequest req) {
        SupplierInvoiceReference inv = new SupplierInvoiceReference();
        inv.setSupplierId(req.supplierId());
        inv.setInvoiceNo(req.invoiceNo());
        inv.setInvoiceDate(req.invoiceDate() != null ? java.time.LocalDate.parse(req.invoiceDate())
                : java.time.LocalDate.now());
        inv.setDueDate(req.dueDate() != null ? java.time.LocalDate.parse(req.dueDate()) : null);
        inv.setPoId(req.poId());
        inv.setGrnId(req.grnId());
        inv.setInvoiceAmount(req.invoiceAmount());
        inv.setAdvanceAmount(req.advanceAmount());
        inv.setCreditNoteAmount(req.creditNoteAmount());
        inv.setPaymentTerms(req.paymentTerms());
        inv.setNotes(req.notes());
        inv.setInputCgst(req.inputCgst() == null ? java.math.BigDecimal.ZERO : req.inputCgst());
        inv.setInputSgst(req.inputSgst() == null ? java.math.BigDecimal.ZERO : req.inputSgst());
        inv.setInputIgst(req.inputIgst() == null ? java.math.BigDecimal.ZERO : req.inputIgst());
        return toMap(service.createInvoice(inv));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BALANCE_VIEW + "')")
    public Map<String, Object> get(@PathVariable UUID id) {
        return toMap(service.require(id));
    }

    @PostMapping("/{id}/void")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    public Map<String, Object> voidInvoice(@PathVariable UUID id, @RequestBody(required = false) VoidRequest body) {
        return toMap(service.voidInvoice(id, body == null ? null : body.reason()));
    }

    @GetMapping("/supplier/{supplierId}/transactions")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BALANCE_VIEW + "')")
    public List<Map<String, Object>> transactions(@PathVariable UUID supplierId,
                                                  @RequestParam(defaultValue = "100") int limit) {
        return service.balanceTransactions(supplierId, limit);
    }

    private Map<String, Object> toMap(SupplierInvoiceReference i) {
        String supplierName = jdbc.queryForObject(
                "SELECT name FROM suppliers WHERE id = ?", String.class, i.getSupplierId());
        String poNumber = i.getPoId() == null ? null : jdbc.queryForObject(
                "SELECT po_number FROM purchase_orders WHERE id = ?", String.class, i.getPoId());
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", i.getId().toString());
        m.put("supplierId", i.getSupplierId().toString());
        m.put("supplierName", supplierName == null ? "" : supplierName);
        m.put("invoiceNo", i.getInvoiceNo());
        m.put("invoiceDate", i.getInvoiceDate().toString());
        m.put("dueDate", i.getDueDate() == null ? "" : i.getDueDate().toString());
        m.put("poId", i.getPoId() == null ? "" : i.getPoId().toString());
        m.put("poNumber", poNumber == null ? "" : poNumber);
        m.put("invoiceAmount", i.getInvoiceAmount());
        m.put("advanceAmount", i.getAdvanceAmount());
        m.put("creditNoteAmount", i.getCreditNoteAmount());
        m.put("paidAmount", i.getPaidAmount());
        m.put("remaining", i.remaining());
        m.put("paymentTerms", i.getPaymentTerms() == null ? "" : i.getPaymentTerms());
        m.put("status", i.getStatus());
        m.put("notes", i.getNotes() == null ? "" : i.getNotes());
        m.put("version", i.getVersion());
        return m;
    }
}
