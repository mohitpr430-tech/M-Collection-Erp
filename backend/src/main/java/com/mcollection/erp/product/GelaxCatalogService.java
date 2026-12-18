package com.mcollection.erp.product;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.mcollection.erp.audit.AuditService;
import com.mcollection.erp.company.CompanyRepository;
import com.mcollection.erp.costing.CostingService;
import com.mcollection.erp.identity.Permissions;
import com.mcollection.erp.identity.security.SecurityUtils;
import com.mcollection.erp.inventory.StockPostingService;
import com.mcollection.erp.product.variant.ProductVariant;
import com.mcollection.erp.product.variant.ProductVariantRepository;
import com.mcollection.erp.shared.api.ApiExceptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
public class GelaxCatalogService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final StockPostingService stockPosting;
    private final CostingService costing;
    private final CompanyRepository companies;
    private final AuditService audit;
    private final JdbcTemplate jdbc;

    public GelaxCatalogService(ProductRepository products,
                               ProductVariantRepository variants,
                               StockPostingService stockPosting,
                               CostingService costing,
                               CompanyRepository companies,
                               AuditService audit,
                               JdbcTemplate jdbc) {
        this.products = products;
        this.variants = variants;
        this.stockPosting = stockPosting;
        this.costing = costing;
        this.companies = companies;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    public record SizeStockLine(
            String sizeValue,
            String packaging,
            String colorName,
            BigDecimal qty,
            BigDecimal sellingPrice,
            BigDecimal purchaseCost,
            UUID warehouseId,
            UUID locationId
    ) {}

    public record CreateMasterProductRequest(
            String name,
            String modelName,
            String origin,
            String qualityGrade,
            String packagingDefault,
            String hsnCode,
            UUID categoryId,
            UUID brandId,
            String description,
            UUID mainImageId,
            List<SizeStockLine> sizes
    ) {}

    @Transactional
    public Map<String, Object> createMasterProduct(CreateMasterProductRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new ApiExceptions.ValidationException("Product name is required.");
        }
        String model = (req.modelName() != null && !req.modelName().isBlank())
                ? req.modelName().trim() : req.name().trim();
        String origin = normalizeOrigin(req.origin());
        String packagingDefault = normalizePackaging(req.packagingDefault());

        UUID companyId = companies.findAll().stream().findFirst()
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Company not configured"))
                .getId();
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;

        String code = generateUniqueProductCode(origin, model);

        Product p = new Product();
        p.setCompanyId(companyId);
        p.setType("SHOES");
        p.setCode(code);
        p.setArticleNo(model.toUpperCase(Locale.ROOT));
        p.setName(req.name().trim());
        p.setModelName(model);
        p.setOrigin(origin);
        p.setQualityGrade(req.qualityGrade() != null ? req.qualityGrade().trim() : null);
        p.setPackagingDefault(packagingDefault);
        p.setHsnCode(req.hsnCode() != null && !req.hsnCode().isBlank() ? req.hsnCode().trim() : null);
        p.setCategoryId(req.categoryId());
        p.setBrandId(req.brandId());
        p.setDescription(req.description());
        p.setMainImageId(req.mainImageId());
        p.setStatus("ACTIVE");
        p.setCreatedBy(userId);
        p.setUpdatedBy(userId);
        p = products.save(p);

        String qrToken = ensureQrToken(p.getId(), userId);
        boolean canSetCost = SecurityUtils.hasPermission(Permissions.PURCHASE_COST_VIEW);

        List<Map<String, Object>> createdVariants = new ArrayList<>();
        List<SizeStockLine> lines = req.sizes() != null ? req.sizes() : List.of();
        for (SizeStockLine line : lines) {
            if (line.sizeValue() == null || line.sizeValue().isBlank()) continue;
            String sizeVal = line.sizeValue().trim();
            String pkg = normalizePackaging(line.packaging() != null ? line.packaging() : packagingDefault);
            String pkgTag = "BOX".equals(pkg) ? "B" : "NB";
            String sku = (code + "-" + sizeVal.replaceAll("[^A-Za-z0-9]", "") + "-" + pkgTag)
                    .toUpperCase(Locale.ROOT);
            if (sku.length() > 40) sku = sku.substring(0, 40);

            ProductVariant v = new ProductVariant();
            v.setProductId(p.getId());
            v.setSku(sku);
            v.setSizeSystem("IND");
            v.setSizeValue(sizeVal);
            v.setColorName(line.colorName() != null ? line.colorName().trim() : null);
            v.setPackaging(pkg);
            v.setOrigin(origin);
            v.setSellingPrice(line.sellingPrice());
            v.setCurrency("INR");
            v.setStatus("ACTIVE");
            v = variants.save(v);

            BigDecimal qty = line.qty() != null ? line.qty() : BigDecimal.ZERO;
            if (qty.compareTo(BigDecimal.ZERO) > 0 && line.warehouseId() != null && line.locationId() != null) {
                stockPosting.postAdd(
                        line.warehouseId(),
                        line.locationId(),
                        v.getId(),
                        StockPostingService.SELLABLE,
                        qty,
                        "OPENING_STOCK",
                        code,
                        "Initial stock on product creation",
                        null,
                        null
                );
            }
            if (canSetCost && line.purchaseCost() != null && line.purchaseCost().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal costQty = qty.compareTo(BigDecimal.ZERO) > 0 ? qty : BigDecimal.ONE;
                costing.applyGrnReceipt(v.getId(), costQty, line.purchaseCost(), null, null, origin, code);
            }

            Map<String, Object> vMap = new LinkedHashMap<>();
            vMap.put("id", v.getId());
            vMap.put("sku", v.getSku());
            vMap.put("sizeValue", v.getSizeValue());
            vMap.put("packaging", v.getPackaging());
            vMap.put("qty", qty);
            vMap.put("sellingPrice", v.getSellingPrice());
            createdVariants.add(vMap);
        }

        audit.record("MASTER_PRODUCT_CREATED", "PRODUCT", p.getId(),
                Map.of("code", code, "origin", origin, "model", model, "variantCount", createdVariants.size()));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", p.getId());
        out.put("code", p.getCode());
        out.put("name", p.getName());
        out.put("modelName", p.getModelName());
        out.put("origin", p.getOrigin());
        out.put("qualityGrade", p.getQualityGrade());
        out.put("packagingDefault", p.getPackagingDefault());
        out.put("qrToken", qrToken);
        out.put("variants", createdVariants);
        return out;
    }

    public String generateUniqueProductCode(String origin, String modelName) {
        String prefix = "INDIA".equalsIgnoreCase(origin) ? "IN" : "CN";
        String slug = modelName == null ? "SHOE" : modelName.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (slug.isEmpty()) slug = "SHOE";
        if (slug.length() > 10) slug = slug.substring(0, 10);
        Long seq = jdbc.queryForObject("SELECT nextval('product_code_seq')", Long.class);
        long n = seq != null ? seq : System.currentTimeMillis() % 1000000L;
        return String.format("%s-%s-%06d", prefix, slug, n);
    }

    @Transactional
    public String ensureQrToken(UUID productId, UUID userId) {
        List<String> existing = jdbc.queryForList(
                "SELECT token FROM product_qr_tokens WHERE product_id = ? AND is_active = TRUE LIMIT 1",
                String.class, productId);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("""
                INSERT INTO product_qr_tokens (id, product_id, token, is_active, created_by)
                VALUES (?, ?, ?, TRUE, ?)
                """, UUID.randomUUID(), productId, token, userId);
        return token;
    }

    public Map<String, Object> getProductQrInfo(UUID productId) {
        Product p = products.findById(productId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Product not found"));
        var actor = SecurityUtils.currentUser();
        UUID userId = actor != null ? actor.userId() : null;
        String token = ensureQrToken(productId, userId);
        return Map.of(
                "productId", p.getId(),
                "productCode", p.getCode(),
                "productName", p.getName(),
                "modelName", p.getModelName() != null ? p.getModelName() : p.getName(),
                "origin", p.getOrigin() != null ? p.getOrigin() : "CHINA",
                "token", token,
                "qrPath", "/q/" + token
        );
    }

    public byte[] renderQrPng(String content, int size) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 1
            );
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, size, size, hints);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            com.google.zxing.client.j2se.MatrixToImageWriter.writeToStream(matrix, "PNG", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to render QR code", e);
        }
    }

    /**
     * Public read-only QR lookup: exposes ONLY live product & warehouse/rack/shelf availability.
     * Never exposes internal database IDs, purchase costs, margins, customer info, or financials.
     */
    public Map<String, Object> getPublicQrProduct(String token) {
        List<Map<String, Object>> prodRows = jdbc.queryForList("""
                SELECT p.id, p.code, p.name, COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin, p.quality_grade,
                       COALESCE(p.packaging_default, 'BOX') AS packaging_default,
                       p.main_image_id, p.updated_at
                FROM product_qr_tokens t
                JOIN products p ON p.id = t.product_id
                WHERE t.token = ? AND t.is_active = TRUE
                LIMIT 1
                """, token);
        if (prodRows.isEmpty()) {
            throw new ApiExceptions.NotFoundException("QR label not found or inactive.");
        }
        Map<String, Object> p = prodRows.get(0);
        UUID productId = (UUID) p.get("id");

        List<Map<String, Object>> balanceRows = jdbc.queryForList("""
                SELECT pv.size_value, COALESCE(pv.packaging, 'BOX') AS packaging,
                       w.name AS warehouse_name,
                       COALESCE(parent_loc.code, wl.code) AS rack_code,
                       wl.code AS shelf_code,
                       COALESCE(sb.on_hand_qty - sb.reserved_qty, 0) AS available_qty,
                       sb.updated_at AS stock_updated_at
                FROM product_variants pv
                LEFT JOIN stock_balances sb ON sb.variant_id = pv.id AND sb.stock_status = 'SELLABLE'
                LEFT JOIN warehouse_locations wl ON wl.id = sb.location_id
                LEFT JOIN warehouse_locations parent_loc ON parent_loc.id = wl.parent_id
                LEFT JOIN warehouses w ON w.id = sb.warehouse_id
                WHERE pv.product_id = ? AND pv.status = 'ACTIVE'
                ORDER BY pv.size_value, pv.packaging, w.name, wl.code
                """, productId);

        Map<String, Map<String, Object>> sizeMap = new LinkedHashMap<>();
        BigDecimal totalPairs = BigDecimal.ZERO;
        OffsetDateTime lastUpdated = toOffsetDateTime(p.get("updated_at"));

        for (Map<String, Object> row : balanceRows) {
            String sizeVal = Objects.toString(row.get("size_value"), "STD");
            String pkg = Objects.toString(row.get("packaging"), "BOX");
            String key = sizeVal + "|" + pkg;
            BigDecimal qty = toBigDecimal(row.get("available_qty"));
            if (qty.compareTo(BigDecimal.ZERO) < 0) qty = BigDecimal.ZERO;
            totalPairs = totalPairs.add(qty);

            OffsetDateTime rowTime = toOffsetDateTime(row.get("stock_updated_at"));
            if (rowTime != null && (lastUpdated == null || rowTime.isAfter(lastUpdated))) {
                lastUpdated = rowTime;
            }

            Map<String, Object> sizeEntry = sizeMap.computeIfAbsent(key, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("sizeValue", sizeVal);
                m.put("packaging", pkg);
                m.put("availableQty", BigDecimal.ZERO);
                m.put("locations", new ArrayList<Map<String, Object>>());
                return m;
            });
            sizeEntry.put("availableQty", ((BigDecimal) sizeEntry.get("availableQty")).add(qty));

            if (row.get("warehouse_name") != null && qty.compareTo(BigDecimal.ZERO) > 0) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> locs = (List<Map<String, Object>>) sizeEntry.get("locations");
                Map<String, Object> loc = new LinkedHashMap<>();
                loc.put("warehouseName", row.get("warehouse_name"));
                loc.put("rackCode", row.get("rack_code"));
                loc.put("shelfCode", row.get("shelf_code"));
                loc.put("qty", qty);
                locs.add(loc);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("productCode", p.get("code"));
        out.put("productName", p.get("name"));
        out.put("modelName", p.get("model_name"));
        out.put("origin", p.get("origin"));
        out.put("qualityGrade", p.get("quality_grade"));
        out.put("packagingDefault", p.get("packaging_default"));
        out.put("hasImage", p.get("main_image_id") != null);
        out.put("imageUrl", p.get("main_image_id") != null ? "/api/v1/public/media/" + p.get("main_image_id") + "/raw" : null);
        out.put("totalAvailablePairs", totalPairs);
        out.put("lastUpdated", lastUpdated != null ? lastUpdated.atZoneSameInstant(IST).toString() : null);
        out.put("sizes", new ArrayList<>(sizeMap.values()));
        return out;
    }

    /**
     * Detailed China vs India Product Overview for Dashboard Total Products drilldown.
     */
    public Map<String, Object> getCatalogOverview(String originFilter, String query, String packagingFilter) {
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT p.id, p.code, p.name, COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin, p.quality_grade,
                       COALESCE(p.packaging_default, 'BOX') AS packaging_default,
                       p.main_image_id, p.status, c.name AS category_name,
                       t.token AS qr_token,
                       pv.id AS variant_id, pv.sku, pv.size_value,
                       COALESCE(pv.packaging, 'BOX') AS variant_packaging,
                       pv.selling_price,
                       w.name AS warehouse_name,
                       COALESCE(parent_loc.code, wl.code) AS rack_code,
                       wl.code AS shelf_code,
                       COALESCE(sb.on_hand_qty - sb.reserved_qty, 0) AS available_qty
                FROM products p
                LEFT JOIN categories c ON c.id = p.category_id
                LEFT JOIN product_qr_tokens t ON t.product_id = p.id AND t.is_active = TRUE
                LEFT JOIN product_variants pv ON pv.product_id = p.id AND pv.status = 'ACTIVE'
                LEFT JOIN stock_balances sb ON sb.variant_id = pv.id AND sb.stock_status = 'SELLABLE'
                LEFT JOIN warehouse_locations wl ON wl.id = sb.location_id
                LEFT JOIN warehouse_locations parent_loc ON parent_loc.id = wl.parent_id
                LEFT JOIN warehouses w ON w.id = sb.warehouse_id
                WHERE p.status <> 'ARCHIVED'
                ORDER BY p.created_at DESC, pv.size_value
                """);

        Map<UUID, Map<String, Object>> productMap = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            UUID pid = (UUID) r.get("id");
            String origin = Objects.toString(r.get("origin"), "CHINA");
            if (originFilter != null && !originFilter.isBlank() && !"ALL".equalsIgnoreCase(originFilter)
                    && !origin.equalsIgnoreCase(originFilter)) {
                continue;
            }
            String name = Objects.toString(r.get("name"), "");
            String model = Objects.toString(r.get("model_name"), "");
            String code = Objects.toString(r.get("code"), "");
            if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)
                    && !model.toLowerCase(Locale.ROOT).contains(q)
                    && !code.toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            String varPkg = Objects.toString(r.get("variant_packaging"), "BOX");
            if (packagingFilter != null && !packagingFilter.isBlank() && !"ALL".equalsIgnoreCase(packagingFilter)
                    && r.get("variant_id") != null && !varPkg.equalsIgnoreCase(packagingFilter)) {
                continue;
            }

            Map<String, Object> prod = productMap.computeIfAbsent(pid, id -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", id);
                m.put("code", code);
                m.put("name", name);
                m.put("modelName", model);
                m.put("origin", origin);
                m.put("qualityGrade", r.get("quality_grade"));
                m.put("packagingDefault", r.get("packaging_default"));
                m.put("categoryName", r.get("category_name"));
                m.put("mainImageId", r.get("main_image_id"));
                m.put("qrToken", r.get("qr_token"));
                m.put("totalAvailablePairs", BigDecimal.ZERO);
                m.put("sizes", new LinkedHashMap<UUID, Map<String, Object>>());
                return m;
            });

            UUID vid = (UUID) r.get("variant_id");
            if (vid != null) {
                @SuppressWarnings("unchecked")
                Map<UUID, Map<String, Object>> sizes = (Map<UUID, Map<String, Object>>) prod.get("sizes");
                Map<String, Object> vMap = sizes.computeIfAbsent(vid, k -> {
                    Map<String, Object> vm = new LinkedHashMap<>();
                    vm.put("variantId", vid);
                    vm.put("sku", r.get("sku"));
                    vm.put("sizeValue", r.get("size_value"));
                    vm.put("packaging", varPkg);
                    vm.put("sellingPrice", r.get("selling_price"));
                    vm.put("availableQty", BigDecimal.ZERO);
                    vm.put("locations", new ArrayList<Map<String, Object>>());
                    return vm;
                });

                BigDecimal avail = toBigDecimal(r.get("available_qty"));
                if (avail.compareTo(BigDecimal.ZERO) > 0) {
                    vMap.put("availableQty", ((BigDecimal) vMap.get("availableQty")).add(avail));
                    prod.put("totalAvailablePairs", ((BigDecimal) prod.get("totalAvailablePairs")).add(avail));
                    if (r.get("warehouse_name") != null) {
                        @SuppressWarnings("unchecked")
                        List<Map<String, Object>> locs = (List<Map<String, Object>>) vMap.get("locations");
                        locs.add(Map.of(
                                "warehouseName", r.get("warehouse_name"),
                                "rackCode", Objects.toString(r.get("rack_code"), ""),
                                "shelfCode", Objects.toString(r.get("shelf_code"), ""),
                                "qty", avail
                        ));
                    }
                }
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();
        int chinaProducts = 0;
        int indiaProducts = 0;
        BigDecimal chinaPairs = BigDecimal.ZERO;
        BigDecimal indiaPairs = BigDecimal.ZERO;

        for (Map<String, Object> prod : productMap.values()) {
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Object>> sizesMap = (Map<UUID, Map<String, Object>>) prod.get("sizes");
            prod.put("sizes", new ArrayList<>(sizesMap.values()));
            items.add(prod);

            BigDecimal pairs = (BigDecimal) prod.get("totalAvailablePairs");
            if ("INDIA".equalsIgnoreCase(Objects.toString(prod.get("origin"), ""))) {
                indiaProducts++;
                indiaPairs = indiaPairs.add(pairs);
            } else {
                chinaProducts++;
                chinaPairs = chinaPairs.add(pairs);
            }
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chinaProducts", chinaProducts);
        out.put("chinaPairs", chinaPairs);
        out.put("indiaProducts", indiaProducts);
        out.put("indiaPairs", indiaPairs);
        out.put("totalProducts", items.size());
        out.put("totalPairs", chinaPairs.add(indiaPairs));
        out.put("items", items);
        return out;
    }

    /**
     * Real-time Rack -> Shelf inventory overview for a warehouse, reconciled directly from stock_balances.
     */
    public Map<String, Object> getWarehouseRacksOverview(UUID warehouseId) {
        List<Map<String, Object>> locations = jdbc.queryForList("""
                SELECT id, parent_id, location_type AS level, code, name
                FROM warehouse_locations
                WHERE warehouse_id = ? AND status = 'ACTIVE'
                ORDER BY location_type, code
                """, warehouseId);

        List<Map<String, Object>> stockRows = jdbc.queryForList("""
                SELECT sb.location_id, sb.variant_id, sb.on_hand_qty, sb.reserved_qty,
                       p.id AS product_id, p.code AS product_code, p.name AS product_name,
                       COALESCE(p.model_name, p.name) AS model_name,
                       COALESCE(p.origin, 'CHINA') AS origin, p.main_image_id,
                       pv.size_value, COALESCE(pv.packaging, 'BOX') AS packaging, pv.sku
                FROM stock_balances sb
                JOIN product_variants pv ON pv.id = sb.variant_id
                JOIN products p ON p.id = pv.product_id
                WHERE sb.warehouse_id = ? AND sb.stock_status = 'SELLABLE' AND sb.on_hand_qty > 0
                ORDER BY p.name, pv.size_value
                """, warehouseId);

        Map<UUID, List<Map<String, Object>>> stockByLoc = new HashMap<>();
        for (Map<String, Object> s : stockRows) {
            UUID locId = (UUID) s.get("location_id");
            stockByLoc.computeIfAbsent(locId, k -> new ArrayList<>()).add(s);
        }

        Map<UUID, Map<String, Object>> locById = new LinkedHashMap<>();
        for (Map<String, Object> l : locations) {
            locById.put((UUID) l.get("id"), l);
        }

        // Group shelves/slots under their rack (or zone/root if no rack parent)
        Map<UUID, Map<String, Object>> rackMap = new LinkedHashMap<>();
        for (Map<String, Object> l : locations) {
            String level = Objects.toString(l.get("level"), "");
            if ("RACK".equalsIgnoreCase(level) || "ZONE".equalsIgnoreCase(level) || l.get("parent_id") == null) {
                if ("RACK".equalsIgnoreCase(level) || locations.stream().noneMatch(x -> "RACK".equalsIgnoreCase(Objects.toString(x.get("level"), "")))) {
                    UUID rid = (UUID) l.get("id");
                    Map<String, Object> rack = new LinkedHashMap<>();
                    rack.put("rackId", rid);
                    rack.put("rackCode", l.get("code"));
                    rack.put("rackName", l.get("name"));
                    rack.put("totalPairs", BigDecimal.ZERO);
                    rack.put("productModelIds", new HashSet<UUID>());
                    rack.put("occupiedShelves", 0);
                    rack.put("totalShelves", 0);
                    rack.put("shelves", new ArrayList<Map<String, Object>>());
                    rackMap.put(rid, rack);
                }
            }
        }

        for (Map<String, Object> l : locations) {
            UUID lid = (UUID) l.get("id");
            UUID parentId = (UUID) l.get("parent_id");
            UUID rackId = rackMap.containsKey(lid) ? lid
                    : (parentId != null && rackMap.containsKey(parentId) ? parentId : findAncestorRack(parentId, locById, rackMap));
            if (rackId == null) continue;

            List<Map<String, Object>> items = stockByLoc.getOrDefault(lid, List.of());
            if (!lid.equals(rackId) || !items.isEmpty()) {
                BigDecimal shelfPairs = BigDecimal.ZERO;
                List<Map<String, Object>> shelfItems = new ArrayList<>();
                @SuppressWarnings("unchecked")
                Set<UUID> models = (Set<UUID>) rackMap.get(rackId).get("productModelIds");
                for (Map<String, Object> s : items) {
                    BigDecimal qty = toBigDecimal(s.get("on_hand_qty"));
                    shelfPairs = shelfPairs.add(qty);
                    models.add((UUID) s.get("product_id"));
                    Map<String, Object> itemMap = new LinkedHashMap<>();
                    itemMap.put("variantId", s.get("variant_id"));
                    itemMap.put("productId", s.get("product_id"));
                    itemMap.put("productCode", s.get("product_code"));
                    itemMap.put("productName", s.get("product_name"));
                    itemMap.put("modelName", s.get("model_name"));
                    itemMap.put("origin", s.get("origin"));
                    itemMap.put("mainImageId", s.get("main_image_id"));
                    itemMap.put("sizeValue", Objects.toString(s.get("size_value"), "STD"));
                    itemMap.put("packaging", s.get("packaging"));
                    itemMap.put("sku", s.get("sku"));
                    itemMap.put("qty", qty);
                    shelfItems.add(itemMap);
                }

                Map<String, Object> rack = rackMap.get(rackId);
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> shelves = (List<Map<String, Object>>) rack.get("shelves");
                shelves.add(Map.of(
                        "locationId", lid,
                        "shelfCode", l.get("code"),
                        "shelfName", l.get("name"),
                        "level", l.get("level"),
                        "totalPairs", shelfPairs,
                        "items", shelfItems
                ));
                rack.put("totalShelves", ((Integer) rack.get("totalShelves")) + 1);
                if (shelfPairs.compareTo(BigDecimal.ZERO) > 0) {
                    rack.put("occupiedShelves", ((Integer) rack.get("occupiedShelves")) + 1);
                }
                rack.put("totalPairs", ((BigDecimal) rack.get("totalPairs")).add(shelfPairs));
            }
        }

        List<Map<String, Object>> racks = new ArrayList<>();
        for (Map<String, Object> rack : rackMap.values()) {
            @SuppressWarnings("unchecked")
            Set<UUID> models = (Set<UUID>) rack.remove("productModelIds");
            rack.put("productModels", models.size());
            BigDecimal pairs = (BigDecimal) rack.get("totalPairs");
            rack.put("status", pairs.compareTo(BigDecimal.ZERO) > 0 ? "Occupied" : "Empty");
            racks.add(rack);
        }
        return Map.of("warehouseId", warehouseId, "racks", racks);
    }

    public record TransferStockRequest(
            UUID warehouseId,
            UUID fromLocationId,
            UUID toLocationId,
            UUID variantId,
            BigDecimal quantity,
            String reason
    ) {}

    @Transactional
    public Map<String, Object> transferRackStock(TransferStockRequest req) {
        var mv = stockPosting.postTransfer(
                req.warehouseId(),
                req.fromLocationId(),
                req.toLocationId(),
                req.variantId(),
                StockPostingService.SELLABLE,
                req.quantity(),
                null,
                req.reason() != null && !req.reason().isBlank() ? req.reason().trim() : "Warehouse rack/shelf transfer",
                null
        );
        return Map.of("movementId", mv.getId(), "movementNo", mv.getMovementNo(), "quantity", req.quantity());
    }

    private UUID findAncestorRack(UUID parentId, Map<UUID, Map<String, Object>> locById, Map<UUID, Map<String, Object>> rackMap) {
        UUID cur = parentId;
        int guard = 0;
        while (cur != null && guard++ < 8) {
            if (rackMap.containsKey(cur)) return cur;
            Map<String, Object> node = locById.get(cur);
            cur = node != null ? (UUID) node.get("parent_id") : null;
        }
        return null;
    }

    private static String normalizeOrigin(String origin) {
        return "INDIA".equalsIgnoreCase(origin) ? "INDIA" : "CHINA";
    }

    private static String normalizePackaging(String pkg) {
        if (pkg == null) return "BOX";
        String u = pkg.trim().toUpperCase(Locale.ROOT);
        return ("WITHOUT_BOX".equals(u) || "WITHOUT BOX".equals(u) || "UNBOXED".equals(u)) ? "WITHOUT_BOX" : "BOX";
    }

    private static BigDecimal toBigDecimal(Object val) {
        if (val == null) return BigDecimal.ZERO;
        if (val instanceof BigDecimal bd) return bd;
        return new BigDecimal(val.toString());
    }

    private static OffsetDateTime toOffsetDateTime(Object val) {
        if (val instanceof OffsetDateTime odt) return odt;
        if (val instanceof Timestamp ts) return ts.toInstant().atOffset(IST.getRules().getOffset(ts.toInstant()));
        return null;
    }
}
