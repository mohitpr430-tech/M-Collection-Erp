package com.mcollection.erp.product.media;

import tools.jackson.databind.JsonNode;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.product.Product;
import com.mcollection.erp.product.ProductRepository;
import com.mcollection.erp.product.settings.SystemSettingsService;
import com.mcollection.erp.shared.api.ApiExceptions;
import com.mcollection.erp.shared.storage.StorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Product media use-cases: secure upload (MIME + size validation against
 * settings, executable content rejected), main image selection, ordering,
 * deletion. Binaries are never stored inside product records.
 */
@Service
public class MediaService {

    private final ProductMediaRepository mediaRepo;
    private final ProductRepository products;
    private final StorageService storage;
    private final SystemSettingsService settings;
    private final AuditService audit;

    public MediaService(ProductMediaRepository mediaRepo, ProductRepository products, StorageService storage,
                        SystemSettingsService settings, AuditService audit) {
        this.mediaRepo = mediaRepo;
        this.products = products;
        this.storage = storage;
        this.settings = settings;
        this.audit = audit;
    }

    @Transactional
    public ProductMedia upload(UUID productId, MultipartFile file, boolean makeMain) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        JsonNode limits = settings.get(SystemSettingsService.MEDIA_LIMITS);
        long maxBytes = limits.path("maxFileSizeMb").asLong(5) * 1024L * 1024L;
        List<String> allowed = new ArrayList<>();
        limits.path("allowedMimeTypes").forEach(n -> allowed.add(n.asText()));

        if (file == null || file.isEmpty()) {
            throw new ApiExceptions.ValidationException("Empty file");
        }
        if (file.getSize() > maxBytes) {
            throw new ApiExceptions.ValidationException("File exceeds the configured size limit of "
                    + limits.path("maxFileSizeMb").asLong(5) + " MB");
        }
        String mime = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        if (!allowed.contains(mime)) {
            throw new ApiExceptions.ValidationException("Unsupported media type: " + mime
                    + ". Allowed: " + String.join(", ", allowed));
        }
        // Defensive: reject anything that sniffs like an executable/script by extension too.
        String name = file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename();
        String lower = name.toLowerCase();
        if (lower.endsWith(".exe") || lower.endsWith(".bat") || lower.endsWith(".cmd") || lower.endsWith(".sh")
                || lower.endsWith(".js") || lower.endsWith(".html") || lower.endsWith(".svg")) {
            throw new ApiExceptions.ValidationException("Executable or script files are not allowed");
        }

        String sha256;
        try (InputStream in = file.getInputStream()) {
            sha256 = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(in.readAllBytes()));
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new ApiExceptions.BadRequestException("Cannot read uploaded file");
        }

        String ext = switch (mime) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> "";
        };
        String key;
        try {
            key = storage.store("media/" + productId, "image" + ext, file.getInputStream());
        } catch (IOException e) {
            throw new ApiExceptions.BadRequestException("Cannot read uploaded file");
        }

        boolean firstImage = mediaRepo.findByProductIdOrderBySortOrderAscCreatedAtAsc(productId).isEmpty();
        boolean main = makeMain || firstImage;

        ProductMedia m = new ProductMedia();
        m.setProductId(productId);
        m.setStorageKey(key);
        m.setOriginalFileName(name);
        m.setMimeType(mime);
        m.setSizeBytes(file.getSize());
        m.setSha256(sha256);
        m.setSortOrder(nextSortOrder(productId));
        m.setMain(main);
        m.setUploadedBy(SecurityUtils.currentUser() != null ? SecurityUtils.currentUser().userId() : null);
        mediaRepo.save(m);

        if (main) {
            clearMainFlag(productId, m.getId());
            product.setMainImageId(m.getId());
            products.save(product);
        }
        audit.record("MEDIA_UPLOADED", "PRODUCT_MEDIA", m.getId(), Map.of(
                "productId", productId.toString(), "mime", mime, "sizeBytes", file.getSize(), "main", main));
        return m;
    }

    @Transactional
    public void setMain(UUID productId, UUID mediaId) {
        ProductMedia target = mediaRepo.findByIdAndProductId(mediaId, productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Media not found for this product"));
        clearMainFlag(productId, mediaId);
        target.setMain(true);
        mediaRepo.save(target);
        Product product = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        product.setMainImageId(mediaId);
        products.save(product);
        audit.record("MEDIA_SET_MAIN", "PRODUCT_MEDIA", mediaId, Map.of("productId", productId.toString()));
    }

    @Transactional
    public void reorder(UUID productId, List<UUID> orderedMediaIds) {
        int order = 10;
        for (UUID mediaId : orderedMediaIds) {
            ProductMedia m = mediaRepo.findByIdAndProductId(mediaId, productId)
                    .orElseThrow(() -> new ApiExceptions.ValidationException("Media does not belong to this product"));
            m.setSortOrder(order);
            mediaRepo.save(m);
            order += 10;
        }
    }

    @Transactional
    public void delete(UUID productId, UUID mediaId) {
        ProductMedia m = mediaRepo.findByIdAndProductId(mediaId, productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Media not found for this product"));
        boolean wasMain = m.isMain();
        storage.delete(m.getStorageKey());
        mediaRepo.delete(m);
        if (wasMain) {
            Product product = products.findById(productId)
                    .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
            if (mediaId.equals(product.getMainImageId())) {
                product.setMainImageId(null);
                products.save(product);
            }
        }
        audit.record("MEDIA_DELETED", "PRODUCT_MEDIA", mediaId, Map.of("productId", productId.toString()));
    }

    public List<ProductMedia> list(UUID productId) {
        return mediaRepo.findByProductIdOrderBySortOrderAscCreatedAtAsc(productId);
    }

    private int nextSortOrder(UUID productId) {
        return mediaRepo.findByProductIdOrderBySortOrderAscCreatedAtAsc(productId).size() * 10 + 10;
    }

    private void clearMainFlag(UUID productId, UUID exceptMediaId) {
        for (ProductMedia m : mediaRepo.findByProductIdOrderBySortOrderAscCreatedAtAsc(productId)) {
            if (m.isMain() && !m.getId().equals(exceptMediaId)) {
                m.setMain(false);
                mediaRepo.save(m);
            }
        }
    }
}
