package com.mcollection.erp.product.media;

import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.storage.StorageService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@Tag(name = "Product Media")
@SecurityRequirement(name = "bearerAuth")
public class MediaController {

    private final MediaService mediaService;
    private final ProductMediaRepository mediaRepo;
    private final StorageService storage;

    public MediaController(MediaService mediaService, ProductMediaRepository mediaRepo, StorageService storage) {
        this.mediaService = mediaService;
        this.mediaRepo = mediaRepo;
        this.storage = storage;
    }

    public record MediaView(String id, String productId, String fileName, String mimeType, long sizeBytes,
                            int sortOrder, boolean main, String uploadedAt) {}

    public record ReorderRequest(List<String> mediaIds) {}

    @PostMapping(value = "/api/v1/products/{id}/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('" + Permissions.MEDIA_UPLOAD + "')")
    public MediaView upload(@PathVariable UUID id,
                            @RequestPart("file") MultipartFile file,
                            @RequestParam(defaultValue = "false") boolean makeMain) {
        return toView(mediaService.upload(id, file, makeMain));
    }

    @GetMapping("/api/v1/products/{id}/media")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public List<MediaView> list(@PathVariable UUID id) {
        return mediaService.list(id).stream().map(MediaController::toView).toList();
    }

    @PutMapping("/api/v1/products/{id}/media/{mediaId}/main")
    @PreAuthorize("hasAuthority('" + Permissions.MEDIA_UPLOAD + "')")
    public Map<String, Boolean> setMain(@PathVariable UUID id, @PathVariable UUID mediaId) {
        mediaService.setMain(id, mediaId);
        return Map.of("ok", true);
    }

    @PutMapping("/api/v1/products/{id}/media/reorder")
    @PreAuthorize("hasAuthority('" + Permissions.MEDIA_UPLOAD + "')")
    public Map<String, Boolean> reorder(@PathVariable UUID id, @RequestBody ReorderRequest request) {
        List<UUID> ids = request.mediaIds().stream().map(UUID::fromString).toList();
        mediaService.reorder(id, ids);
        return Map.of("ok", true);
    }

    @DeleteMapping("/api/v1/products/{id}/media/{mediaId}")
    @PreAuthorize("hasAuthority('" + Permissions.MEDIA_DELETE + "')")
    public Map<String, Boolean> delete(@PathVariable UUID id, @PathVariable UUID mediaId) {
        mediaService.delete(id, mediaId);
        return Map.of("ok", true);
    }

    /** Authenticated raw stream for any media of the product. */
    @GetMapping("/api/v1/media/{mediaId}/raw")
    @PreAuthorize("hasAuthority('" + Permissions.PRODUCT_VIEW + "')")
    public ResponseEntity<InputStreamResource> raw(@PathVariable UUID mediaId) {
        ProductMedia m = mediaRepo.findById(mediaId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Media not found"));
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(m.getMimeType()))
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)))
                .body(new InputStreamResource(storage.open(m.getStorageKey())));
    }

    /**
     * Public image stream — only for a product's MAIN image (referenced by the
     * public QR lookup). Media ids are UUIDs (unguessable); no cost or customer
     * data is exposed.
     */
    @GetMapping("/api/v1/public/media/{mediaId}/raw")
    public ResponseEntity<InputStreamResource> publicRaw(@PathVariable UUID mediaId) {
        ProductMedia m = mediaRepo.findById(mediaId)
                .filter(ProductMedia::isMain)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Media not found"));
        var principal = SecurityUtils.currentUser();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(m.getMimeType()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(6)))
                .body(new InputStreamResource(storage.open(m.getStorageKey())));
    }

    private static MediaView toView(ProductMedia m) {
        return new MediaView(m.getId().toString(), m.getProductId().toString(), m.getOriginalFileName(),
                m.getMimeType(), m.getSizeBytes(), m.getSortOrder(), m.isMain(), m.getCreatedAt().toString());
    }
}
