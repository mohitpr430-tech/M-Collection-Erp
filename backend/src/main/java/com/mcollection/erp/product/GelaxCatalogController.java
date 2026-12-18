package com.mcollection.erp.product;

import com.mcollection.erp.identity.Permissions;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
public class GelaxCatalogController {

    private final GelaxCatalogService service;

    public GelaxCatalogController(GelaxCatalogService service) {
        this.service = service;
    }

    @PostMapping("/api/v1/catalog/master-products")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_CREATE + "')")
    public Map<String, Object> createMasterProduct(@RequestBody GelaxCatalogService.CreateMasterProductRequest req) {
        return service.createMasterProduct(req);
    }

    @GetMapping("/api/v1/catalog/overview")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public Map<String, Object> overview(
            @RequestParam(required = false, defaultValue = "ALL") String origin,
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "ALL") String packaging) {
        return service.getCatalogOverview(origin, q, packaging);
    }

    @PostMapping("/api/v1/catalog/products/{id}/qr")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public Map<String, Object> generateQr(@PathVariable UUID id) {
        return service.getProductQrInfo(id);
    }

    @GetMapping(value = "/api/v1/catalog/products/{id}/qr-image", produces = MediaType.IMAGE_PNG_VALUE)
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public ResponseEntity<byte[]> qrImage(@PathVariable UUID id,
                                          @RequestParam(required = false) String baseUrl,
                                          HttpServletRequest request) {
        Map<String, Object> info = service.getProductQrInfo(id);
        String origin = (baseUrl != null && !baseUrl.isBlank())
                ? baseUrl.replaceAll("/+$", "")
                : request.getScheme() + "://" + request.getServerName()
                + ((request.getServerPort() == 80 || request.getServerPort() == 443) ? "" : ":" + request.getServerPort());
        String qrContent = origin + info.get("qrPath");
        byte[] png = service.renderQrPng(qrContent, 280);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE)
                .cacheControl(CacheControl.noCache())
                .body(png);
    }

    @GetMapping("/api/v1/public/qr/{token}")
    public Map<String, Object> publicQrLookup(@PathVariable String token) {
        return service.getPublicQrProduct(token);
    }

    @GetMapping("/api/v1/warehouses/{id}/racks-overview")
    @PreAuthorize("hasAuthority('" + Permissions.WAREHOUSE_VIEW + "')")
    public Map<String, Object> warehouseRacksOverview(@PathVariable UUID id) {
        return service.getWarehouseRacksOverview(id);
    }

    @PostMapping("/api/v1/warehouses/transfer-stock")
    @PreAuthorize("hasAuthority('" + Permissions.INVENTORY_MOVEMENT_CREATE + "')")
    public Map<String, Object> transferRackStock(@RequestBody GelaxCatalogService.TransferStockRequest req) {
        return service.transferRackStock(req);
    }
}
