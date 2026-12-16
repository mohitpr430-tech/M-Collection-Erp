package com.mcollection.erp.gst;

import com.mcollection.erp.identity.Permissions;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** GST returns preparation/lifecycle, GSTR-2B reconciliation, compliance and portals. */
@RestController
@RequestMapping("/api/v1/gst")
public class GstReturnsController {

    private final GstReturnService returns;
    private final Gst2bService twoB;
    private final GstComplianceService compliance;
    private final GstPortalService portal;

    public GstReturnsController(GstReturnService returns, Gst2bService twoB,
                                GstComplianceService compliance, GstPortalService portal) {
        this.returns = returns;
        this.twoB = twoB;
        this.compliance = compliance;
        this.portal = portal;
    }

    @GetMapping("/returns")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<GstReturnPeriod> list() { return returns.list(); }

    @PostMapping("/returns/prepare")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RETURN_PREPARE + "')")
    public Map<String, Object> prepare(@RequestBody Map<String, Object> req) {
        String returnType = String.valueOf(req.get("returnType"));
        String period = String.valueOf(req.get("period"));
        if ("GSTR3B".equals(returnType)) return returns.prepareGstr3b(period);
        return returns.prepareGstr1(period);
    }

    @GetMapping("/returns/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public Map<String, Object> view(@PathVariable UUID id) { return returns.view(id); }

    @PostMapping("/returns/{id}/approve")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RETURN_APPROVE + "')")
    public GstReturnPeriod approve(@PathVariable UUID id) { return returns.approve(id); }

        public record WaiveRequest(String code, String note) {}

    @PostMapping("/returns/{id}/waive")
    public GstReturnPeriod waive(@PathVariable UUID id, @org.springframework.web.bind.annotation.RequestBody WaiveRequest req) {
        return returns.waive(id, req.code(), req.note());
    }

    @PostMapping("/returns/{id}/export")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RETURN_EXPORT + "')")
    public Map<String, Object> export(@PathVariable UUID id) { return returns.export(id); }

    public record FilingRequest(String confirmationRef, boolean withError) {}

    @PostMapping("/returns/{id}/file-confirmation")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RETURN_FILE_STATUS_UPDATE + "')")
    public GstReturnPeriod fileConfirmation(@PathVariable UUID id, @RequestBody FilingRequest req) {
        return returns.recordFiling(id, req.confirmationRef(), req.withError());
    }

    // ------------------------------------------------------------------ 2B

    @PostMapping("/2b/import")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RECONCILIATION_MANAGE + "')")
    public Map<String, Object> import2b(@RequestBody Map<String, Object> req) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) req.get("rows");
        Map<String, Object> result = twoB.import2b(String.valueOf(req.get("period")),
                String.valueOf(req.getOrDefault("fileName", "gstr-2b.json")), rows);
        // reconcile in its own transaction AFTER the import commits (JPA visibility)
        twoB.reconcile(String.valueOf(req.get("period")));
        return result;
    }

    @GetMapping("/2b/reconciliation")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<Map<String, Object>> reconciliation(@RequestParam String period) {
        return twoB.dashboard(period);
    }

    public record ResolveRequest(String note) {}

    @PostMapping("/2b/reconciliation/{id}/resolve")
    @PreAuthorize("hasAuthority('" + Permissions.GST_RECONCILIATION_MANAGE + "')")
    public Map<String, Object> resolve(@PathVariable UUID id, @RequestBody ResolveRequest req) {
        return twoB.resolve(id, req.note());
    }

    // ------------------------------------------------------------------ compliance

    @PostMapping("/compliance/scan")
    @PreAuthorize("hasAuthority('" + Permissions.GST_COMPLIANCE_VIEW + "')")
    public Map<String, Object> scan(@RequestBody Map<String, Object> req) {
        return compliance.scan(String.valueOf(req.get("period")));
    }

    @GetMapping("/compliance-issues")
    @PreAuthorize("hasAuthority('" + Permissions.GST_COMPLIANCE_VIEW + "')")
    public List<GstComplianceIssue> issues(@RequestParam(required = false) String status) {
        return compliance.list(status);
    }

    public record IssueResolveRequest(String status, String note) {}

    @PostMapping("/compliance-issues/{id}/resolve")
    @PreAuthorize("hasAuthority('" + Permissions.GST_COMPLIANCE_RESOLVE + "')")
    public GstComplianceIssue resolveIssue(@PathVariable UUID id, @RequestBody IssueResolveRequest req) {
        return compliance.resolve(id, req.status(), req.note());
    }

    // ------------------------------------------------------------------ e-invoice + e-way

    @PostMapping("/einvoice/{snapshotId}/generate")
    @PreAuthorize("hasAuthority('" + Permissions.GST_EINVOICE_MANAGE + "')")
    public Map<String, Object> einvoiceGenerate(@PathVariable UUID snapshotId) {
        return portal.requestEinvoice(snapshotId);
    }

    @PostMapping("/einvoice/{snapshotId}/irp-response")
    @PreAuthorize("hasAuthority('" + Permissions.GST_EINVOICE_MANAGE + "')")
    public Map<String, Object> einvoiceResponse(@PathVariable UUID snapshotId,
                                                @RequestBody Map<String, Object> response) {
        return portal.recordIrpResponse(snapshotId, response);
    }

    @GetMapping("/einvoice/{snapshotId}")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public Map<String, Object> einvoice(@PathVariable UUID snapshotId) {
        return portal.einvoiceForSnapshot(snapshotId);
    }

    @GetMapping("/einvoice-register")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<Map<String, Object>> einvoiceRegister() { return portal.einvoiceRegister(); }

    @PostMapping("/ewaybill/generate")
    @PreAuthorize("hasAuthority('" + Permissions.GST_EWAYBILL_MANAGE + "')")
    public Map<String, Object> ewayGenerate(@RequestBody Map<String, Object> req) {
        return portal.generateEwayBill(req);
    }

    @PostMapping("/ewaybill/{id}/portal-response")
    @PreAuthorize("hasAuthority('" + Permissions.GST_EWAYBILL_MANAGE + "')")
    public Map<String, Object> ewayResponse(@PathVariable UUID id, @RequestBody Map<String, Object> response) {
        return portal.recordEwbResponse(id, response);
    }

    @PostMapping("/ewaybill/{id}/cancel")
    @PreAuthorize("hasAuthority('" + Permissions.GST_EWAYBILL_MANAGE + "')")
    public Map<String, Object> ewayCancel(@PathVariable UUID id, @RequestBody Map<String, Object> body) {
        return portal.cancelEwayBill(id, (String) body.get("reason"));
    }

    @GetMapping("/ewaybill/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public GstEwaybillRecord eway(@PathVariable UUID id) {
        return portal.ewaybillRecord(id);
    }

    @GetMapping("/ewaybill-register")
    @PreAuthorize("hasAuthority('" + Permissions.GST_VIEW + "')")
    public List<Map<String, Object>> ewayRegister() { return portal.ewaybillRegister(); }
}
