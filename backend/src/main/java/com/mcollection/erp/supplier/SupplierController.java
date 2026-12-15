package com.mcollection.erp.supplier;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.api.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/suppliers")
public class SupplierController {

    private final SupplierService service;

    public SupplierController(SupplierService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_VIEW + "')")
    public PageResponse<SupplierDtos.View> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String origin,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String country,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(service.search(q, type, origin, status, country, page, size),
                this::toViewSupplier);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_CREATE + "')")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierDtos.View create(@RequestBody SupplierDtos.CreateRequest req) {
        return service.create(req);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_VIEW + "')")
    public SupplierDtos.View get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    public SupplierDtos.View update(@PathVariable UUID id, @RequestParam("v") Long version,
                                    @RequestBody SupplierDtos.UpdateRequest req) {
        return service.update(id, version, req);
    }

    @PostMapping("/{id}/block")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BLOCK + "')")
    public SupplierDtos.View block(@PathVariable UUID id,
                                   @RequestBody(required = false) Map<String, String> body) {
        return service.setStatus(id, SupplierService.STATUS_BLOCKED,
                body == null ? null : body.get("reason"));
    }

    @PostMapping("/{id}/unblock")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BLOCK + "')")
    public SupplierDtos.View unblock(@PathVariable UUID id) {
        return service.setStatus(id, SupplierService.STATUS_ACTIVE, null);
    }

    @PostMapping("/{id}/archive")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    public SupplierDtos.View archive(@PathVariable UUID id) {
        return service.archive(id);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_VIEW + "')")
    public SupplierDtos.HistoryPage history(@PathVariable UUID id,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return service.history(id, page, size);
    }

    @GetMapping("/{id}/outstanding")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_BALANCE_VIEW + "')")
    public SupplierDtos.OutstandingView outstanding(@PathVariable UUID id) {
        return service.outstanding(id);
    }

    @PostMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    public SupplierDtos.DocumentView uploadDocument(@PathVariable UUID id,
                                                    @RequestParam("file") MultipartFile file,
                                                    @RequestParam("docType") String docType) {
        try {
            return service.addDocument(id, docType,
                    file.getOriginalFilename(), file.getContentType(), file.getBytes());
        } catch (java.io.IOException e) {
            throw new ApiExceptions.ValidationException("Could not read uploaded file");
        }
    }

    @GetMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_VIEW + "')")
    public List<SupplierDtos.DocumentView> documents(@PathVariable UUID id) {
        return service.documents(id);
    }

    @GetMapping("/documents/{docId}/raw")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_VIEW + "')")
    public ResponseEntity<InputStream> documentRaw(@PathVariable UUID docId) {
        SupplierDocument d = service.documentMeta(docId);
        return ResponseEntity.ok()
                .header("Content-Type", d.getMimeType())
                .header("Content-Disposition", "inline; filename=\"" + d.getFileName() + "\"")
                .body(service.openDocument(d));
    }

    @DeleteMapping("/documents/{docId}")
    @PreAuthorize("hasAuthority('" + Permissions.SUPPLIER_EDIT + "')")
    public Map<String, Object> deleteDocument(@PathVariable UUID docId) {
        service.deleteDocument(docId);
        return Map.of("deleted", true);
    }

    private SupplierDtos.View toViewSupplier(Supplier s) {
        // detail view for list rows (children omitted at list level for performance)
        return new SupplierDtos.View(s.getId(), s.getCode(), s.getName(), s.getSupplierType(),
                s.getOrigin(), s.getContactPerson(), s.getMobile(), s.getWhatsapp(), s.getEmail(),
                s.getAddressLine(), s.getCity(), s.getState(), s.getCountry(),
                s.getGstin(), s.getPan(), s.getPaymentTerms(),
                s.getCreditLimit(), s.getOpeningBalance(), s.getNotes(),
                s.getStatus(), s.getArchivedAt(), s.getVersion(), List.of(), List.of());
    }
}
