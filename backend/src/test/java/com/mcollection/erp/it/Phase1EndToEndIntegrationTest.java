package com.mcollection.erp.it;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 1 end-to-end suite against real PostgreSQL.
 * Exercises: bootstrap, auth, RBAC enforcement, catalog, products, variants,
 * SKU generation (incl. concurrency), barcode/QR + public lookup safety,
 * CSV import preview/commit, price history, audit immutability, deactivation.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase1EndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwordEncoder;

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken;
    static String pmToken;    // PRODUCT_MANAGER
    static String salesToken; // SALES_USER
    static String brandId;
    static String categoryId;
    static String productId;
    static String variantA;
    static String variantB;
    static String jobId;

    private String login(String email, String password) {
        TestHttp.Response res = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", email, "password", password, "rememberMe", false));
        assertEquals(200, res.status(), "login should succeed for " + email + " → " + res.body());
        return res.jsonMap().get("token").toString();
    }

    // ------------------------------------------------------------------ auth

    @Test
    @Order(1)
    void bootstrapAdminExistsAndLogsIn() {
        Integer users = jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, ADMIN_EMAIL);
        assertEquals(1, users);
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, ADMIN_EMAIL);
        assertTrue(passwordEncoder.matches(ADMIN_PASSWORD, hash), "seeded Argon2id hash must verify");
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        TestHttp.Response me = TestHttp.get(base() + "/auth/me", adminToken);
        assertEquals(200, me.status());
        assertTrue(me.body().contains("superAdmin\":true") || me.body().contains("\"superAdmin\": true"));
    }

    @Test
    @Order(2)
    void loginFailureIsRejectedWithoutEnumeration() {
        TestHttp.Response wrong = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", ADMIN_EMAIL, "password", "wrong-password", "rememberMe", false));
        assertEquals(401, wrong.status());
        TestHttp.Response unknown = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", "ghost@mcollection.in", "password", "nope12345x", "rememberMe", false));
        assertEquals(401, unknown.status());
        assertFalse(unknown.body().toLowerCase().contains("unknown_user"), "no internal reason leak");
    }

    @Test
    @Order(3)
    void protectedEndpointsRequireAuthentication() {
        assertEquals(401, TestHttp.get(base() + "/users", null).status());
        assertEquals(401, TestHttp.get(base() + "/products", null).status());
    }

    // ------------------------------------------------------------- users+RBAC

    @Test
    @Order(10)
    void createUserWithRolesAndVerifyEnforcement() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response pm = TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "pm-" + suffix + "@mcollection.in",
                "password", "ProductMgr!2026",
                "fullName", "Phase1 PM",
                "roles", List.of("PRODUCT_MANAGER")));
        assertEquals(201, pm.status(), "user create failed: " + pm.body());

        TestHttp.Response sales = TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "sales-" + suffix + "@mcollection.in",
                "password", "SalesUser!2026",
                "fullName", "Phase1 Sales",
                "roles", List.of("SALES_USER")));
        assertEquals(201, sales.status());

        pmToken = login("pm-" + suffix + "@mcollection.in", "ProductMgr!2026");
        salesToken = login("sales-" + suffix + "@mcollection.in", "SalesUser!2026");

        assertEquals(403, TestHttp.get(base() + "/users", pmToken).status(),
                "PRODUCT_MANAGER must not list users");
        assertEquals(403, TestHttp.post(base() + "/users", pmToken, Map.of(
                "email", "x" + suffix + "@mcollection.in", "password", "Nope!123456", "fullName", "X")).status(),
                "PRODUCT_MANAGER must not create users");
        // admin CAN list users
        assertEquals(200, TestHttp.get(base() + "/users", adminToken).status());
    }

    // --------------------------------------------------------------- catalog

    @Test
    @Order(20)
    void categoryAndBrandCreation() {
        TestHttp.Response brand = TestHttp.post(base() + "/brands", pmToken, Map.of(
                "name", "PhaseTest Brand", "code", "PTB"));
        assertEquals(201, brand.status(), "brand create failed: " + brand.body());
        brandId = brand.jsonMap().get("id").toString();

        // duplicate brand rejected (case-insensitive)
        assertEquals(409, TestHttp.post(base() + "/brands", pmToken, Map.of("name", "phasetest brand")).status());

        TestHttp.Response tree = TestHttp.get(base() + "/categories", pmToken);
        assertEquals(200, tree.status());
        List<Map<String, Object>> roots = tree.jsonList();
        Map<String, Object> footwear = roots.stream()
                .filter(c -> "FOOTWEAR".equals(((Map<?, ?>) c.get("category")).get("code")))
                .findFirst().orElseThrow(() -> new AssertionError("seeded FOOTWEAR category missing"));
        categoryId = ((Map<?, ?>) footwear.get("category")).get("id").toString();

        TestHttp.Response attrs = TestHttp.get(base() + "/categories/" + categoryId + "/attributes", pmToken);
        assertEquals(200, attrs.status());
        assertTrue(attrs.body().contains("shoe_size_uk"), "effective attributes must include shoe sizes");
        assertTrue(attrs.body().contains("color"));
    }

    @Test
    @Order(21)
    void duplicateCategoryCodeRejected() {
        assertEquals(409, TestHttp.post(base() + "/categories", pmToken, Map.of(
                "name", "Footwear Again", "code", "FOOTWEAR", "type", "SHOES")).status());
    }

    // ------------------------------------------------------- product/variant

    @Test
    @Order(30)
    void productCreationAndVariantRules() {
        String code = "PT-SHOE-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        TestHttp.Response product = TestHttp.post(base() + "/products", pmToken, Map.of(
                "type", "SHOES", "code", code, "articleNo", "AF1X",
                "name", "Phase1 Test Sneaker", "description", "Integration test product",
                "categoryId", categoryId, "brandId", brandId, "origin", "CHINA"));
        assertEquals(201, product.status(), "product create failed: " + product.body());
        productId = product.jsonMap().get("id").toString();

        TestHttp.Response va = TestHttp.post(base() + "/products/" + productId + "/variants", pmToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 8", "colorName", "WHITE",
                "packaging", "BOX", "origin", "CHINA", "sellingPrice", 4999.0, "status", "ACTIVE"));
        assertEquals(201, va.status(), "variant create failed: " + va.body());
        variantA = va.jsonMap().get("id").toString();

        TestHttp.Response vb = TestHttp.post(base() + "/products/" + productId + "/variants", pmToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 9", "colorName", "WHITE",
                "packaging", "BOX", "sellingPrice", 4999.0));
        assertEquals(201, vb.status());
        variantB = vb.jsonMap().get("id").toString();

        // duplicate dimension combination rejected
        TestHttp.Response dup = TestHttp.post(base() + "/products/" + productId + "/variants", pmToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 8", "colorName", "WHITE", "packaging", "BOX"));
        assertEquals(409, dup.status(), "duplicate variant dimensions must be rejected");

        // activation blocked until at least one variant has a SKU
        TestHttp.Response early = TestHttp.put(base() + "/products/" + productId + "/status", pmToken,
                Map.of("status", "ACTIVE"));
        assertEquals(422, early.status(), "activation without SKU must fail validation");
    }

    @Test
    @Order(31)
    void concurrentSkuGenerationProducesDistinctSkus() throws Exception {
        String code = "PT-RACE-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        TestHttp.Response product = TestHttp.post(base() + "/products", adminToken, Map.of(
                "type", "SHOES", "code", code, "name", "Race Test", "categoryId", categoryId));
        String pid = product.jsonMap().get("id").toString();

        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            TestHttp.Response v = TestHttp.post(base() + "/products/" + pid + "/variants", adminToken, Map.of(
                    "sizeSystem", "UK", "sizeValue", "UK " + (5 + i), "colorName", "BLACK"));
            ids.add(v.jsonMap().get("id").toString());
        }
        ExecutorService pool = Executors.newFixedThreadPool(6);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = ids.stream().map(id -> pool.submit(() -> {
            start.await();
            TestHttp.Response res = TestHttp.post(base() + "/variants/" + id + "/generate-sku", adminToken, null);
            assertEquals(201, res.status(), "concurrent generate failed: " + res.body());
            return res.jsonMap().get("sku").toString();
        })).collect(Collectors.toList());
        start.countDown();
        Set<String> skus = new HashSet<>();
        for (Future<String> f : futures) skus.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertEquals(6, skus.size(), "all concurrently generated SKUs must be distinct");
        // platform-independent duplicate check (no array binding quirks)
        Integer total = jdbc.queryForObject("SELECT count(*) FROM product_variants", Integer.class);
        Integer distinct = jdbc.queryForObject("SELECT count(DISTINCT sku) FROM product_variants WHERE sku IS NOT NULL", Integer.class);
        Long withSku = jdbc.queryForObject("SELECT count(*) FROM product_variants WHERE sku IS NOT NULL", Long.class);
        assertEquals(withSku, Long.valueOf(distinct), "every SKU must be globally distinct");
        assertEquals(6, withSku, "six race variants all received SKUs");
        assertEquals(6, skus.size());
    }

    @Test
    @Order(32)
    void skuFollowsConfiguredTemplateAndRegenerationIsControlled() {
        TestHttp.Response res = TestHttp.post(base() + "/variants/" + variantA + "/generate-sku", pmToken, null);
        assertEquals(201, res.status());
        String sku = res.jsonMap().get("sku").toString();
        assertTrue(sku.startsWith("MC-SHO-CH-PTB-AF1X"), "SKU must follow template MC-{CAT}-{ORIGIN}-{BRAND}-{ARTICLE}-…: " + sku);
        assertTrue(sku.endsWith("UK08"), "size segment zero-padded: " + sku);
        assertEquals(409, TestHttp.post(base() + "/variants/" + variantA + "/generate-sku", pmToken, null).status(),
                "regeneration without force must conflict");
    }

    @Test
    @Order(33)
    void productActivatesOnceVariantHasSku() {
        TestHttp.Response res = TestHttp.put(base() + "/products/" + productId + "/status", pmToken,
                Map.of("status", "ACTIVE"));
        assertEquals(200, res.status(), "activation should succeed now: " + res.body());
    }

    // ------------------------------------------------------- barcode/QR

    @Test
    @Order(40)
    void barcodeRegistryAndLookupSafety() {
        TestHttp.Response bc = TestHttp.post(base() + "/variants/" + variantA + "/generate-barcode?symbology=CODE128",
                pmToken, null);
        assertEquals(201, bc.status(), "barcode generate failed: " + bc.body());
        Map<String, Object> barcode = bc.jsonMap();
        String code = barcode.get("code").toString();

        // SALES_USER lacks BARCODE_GENERATE
        assertEquals(403, TestHttp.post(base() + "/variants/" + variantB + "/generate-barcode?symbology=QR", salesToken, null).status());

        // public lookup: identification only — no price, no cost, no customer data
        TestHttp.Response pub = TestHttp.get(base() + "/public/lookup/" + code, null);
        assertEquals(200, pub.status());
        Map<String, Object> pubBody = pub.jsonMap();
        assertEquals("Phase1 Test Sneaker", pubBody.get("productName"));
        assertNotNull(pubBody.get("sku"));
        assertFalse(pubBody.containsKey("sellingPrice"), "public lookup must not expose price");
        assertFalse(String.valueOf(pubBody).contains("cost"), "public lookup must not expose cost");

        // authenticated lookup: SALES_USER holds PRODUCT_VIEW -> sees price; nobody sees cost
        TestHttp.Response asSales = TestHttp.get(base() + "/barcode/lookup/" + code, salesToken);
        assertEquals(200, asSales.status());
        assertTrue(asSales.body().contains("sellingPrice"), "price visible with PRODUCT_VIEW");
        assertFalse(asSales.body().contains("avgCost"), "cost data must never leak without COST_VIEW");
        TestHttp.Response asPm = TestHttp.get(base() + "/barcode/lookup/" + code, pmToken);
        assertTrue(asPm.body().contains("sellingPrice"), "PM sees price in authenticated lookup");
    }

    @Test
    @Order(41)
    void barcodeImageRendersAsPng() {
        TestHttp.Response list = TestHttp.get(base() + "/variants/" + variantA + "/barcode", pmToken);
        List<Map<String, Object>> entries = list.jsonList();
        assertFalse(entries.isEmpty());
        String entryId = entries.get(0).get("id").toString();
        TestHttp.BinaryResponse img = TestHttp.getBinary(base() + "/barcode/" + entryId + "/image.png", pmToken);
        assertEquals(200, img.status(), "image endpoint must render");
        assertTrue(img.contentType().startsWith("image/png"), "content type: " + img.contentType());
        byte[] pngMagic = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int i = 0; i < pngMagic.length; i++) {
            assertEquals(pngMagic[i], img.body()[i], "PNG signature byte " + i);
        }
        assertTrue(img.body().length > 100, "PNG byte length indicates real image: " + img.body().length);
    }

    // ------------------------------------------------------- import/export

    @Test
    @Order(50)
    void csvImportPreviewValidateCommit() {
        String csv = """
                type,name,code,article_no,category_code,brand_name,origin,description,size_system,size_value,color_name,packaging,selling_price
                SHOES,Import Runner,IMP-1,IR9,FOOTWEAR,PhaseTest Brand,CHINA,Imported shoe,UK,UK 8,WHITE,BOX,2999
                SHOES,Import Runner,IMP-1,IR9,FOOTWEAR,PhaseTest Brand,CHINA,Imported shoe,UK,UK 9,WHITE,BOX,2999
                SHOES,Bad Row,IMP-1,IR9,FOOTWEAR,PhaseTest Brand,CHINA,Imported shoe,UK,UK 8,WHITE,BOX,2999
                """;
        // row 3 duplicates code+dimensions of row 1 → must surface as an error row
        TestHttp.Response upload = TestHttp.postMultipart(base() + "/products/import", pmToken,
                "file", "products.csv", csv, "text/csv");
        assertEquals(200, upload.status(), "upload+validate failed: " + upload.body());
        Map<String, Object> job = upload.jsonMap();
        jobId = job.get("id").toString();
        assertEquals(3, ((Number) job.get("totalRows")).intValue());
        assertEquals(2, ((Number) job.get("validRows")).intValue());
        assertEquals(1, ((Number) job.get("errorRows")).intValue());
        assertEquals("AWAITING_REVIEW", job.get("status"));

        // commit: only the 2 valid rows are applied, atomically
        TestHttp.Response commit = TestHttp.post(base() + "/products/import/" + jobId + "/commit", pmToken, null);
        assertEquals(200, commit.status(), "commit failed: " + commit.body());
        assertEquals("COMMITTED", commit.jsonMap().get("status"));

        Integer variantCount = jdbc.queryForObject(
                "SELECT count(*) FROM product_variants v JOIN products p ON p.id = v.product_id WHERE p.code = 'IMP-1'",
                Integer.class);
        assertEquals(2, variantCount, "two valid rows → two variants under IMP-1");

        // committing twice is a conflict
        assertEquals(409, TestHttp.post(base() + "/products/import/" + jobId + "/commit", pmToken, null).status());
    }

    @Test
    @Order(51)
    void csvExportContainsImportedRows() {
        TestHttp.Response res = TestHttp.get(base() + "/products/export", pmToken);
        assertEquals(200, res.status());
        assertTrue(res.body().contains("IMP-1"), "export must contain imported code");
        assertTrue(res.body().contains("type,name,code"), "header present");
    }

    // ------------------------------------------------------- pricing

    @Test
    @Order(60)
    void priceChangeWritesHistoryAndCostIsGated() {
        TestHttp.Response change = TestHttp.put(base() + "/variants/" + variantA + "/price", pmToken,
                Map.of("newPrice", 5499, "reason", "Phase1 UAT"));
        assertEquals(200, change.status());
        assertTrue(TestHttp.get(base() + "/variants/" + variantA + "/price-history", pmToken).body().contains("5499"));
        assertEquals(403, TestHttp.get(base() + "/variants/" + variantA + "/cost", pmToken).status(),
                "PRODUCT_MANAGER must not view costs");
    }

    @Test
    @Order(61)
    void financeUserSeesCostButCannotCreateProducts() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "fin-" + suffix + "@mcollection.in",
                "password", "Finance!2026", "fullName", "Finance User",
                "roles", List.of("FINANCE_USER")));
        String finToken = login("fin-" + suffix + "@mcollection.in", "Finance!2026");
        TestHttp.Response cost = TestHttp.get(base() + "/variants/" + variantA + "/cost", finToken);
        assertEquals(200, cost.status(), "FINANCE_USER has COST_VIEW");
        assertTrue(cost.body().contains("avgCost"));
        assertEquals(403, TestHttp.post(base() + "/products", finToken, Map.of(
                "type", "SHOES", "code", "FINX-" + suffix, "name", "Nope")).status());
    }

    // ------------------------------------------------------- audit

    @Test
    @Order(70)
    void auditTrailRecordsAndIsImmutableAtDbLevel() {
        TestHttp.Response logs = TestHttp.get(base() + "/audit-logs?entityType=PRODUCT&entityId=" + productId, adminToken);
        assertEquals(200, logs.status());
        assertTrue(logs.body().contains("PRODUCT_CREATED"));

        String anyId = jdbc.queryForObject("SELECT id FROM audit_logs LIMIT 1", String.class);
        RuntimeException t = assertThrows(RuntimeException.class,
                () -> jdbc.update("UPDATE audit_logs SET action = 'TAMPERED' WHERE id = ?::uuid", anyId),
                "audit_logs must reject UPDATE (trigger)");
        assertTrue(String.valueOf(t.getCause()).contains("append-only") || t.getMessage() != null && t.getMessage().contains("append-only"),
                "trigger must identify append-only violation: " + t);
        assertThrows(RuntimeException.class,
                () -> jdbc.update("DELETE FROM audit_logs WHERE id = ?::uuid", anyId),
                "audit_logs must reject DELETE (trigger)");
    }

    // ------------------------------------------------------- lifecycle

    @Test
    @Order(71)
    void deactivatedUserLosesAccessImmediately() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response created = TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "temp-" + suffix + "@mcollection.in",
                "password", "TempUser!2026", "fullName", "Temp User",
                "roles", List.of("READ_ONLY_USER")));
        String userId = created.jsonMap().get("id").toString();
        String token = login("temp-" + suffix + "@mcollection.in", "TempUser!2026");
        assertEquals(200, TestHttp.get(base() + "/products", token).status());

        assertEquals(200, TestHttp.put(base() + "/users/" + userId + "/status", adminToken, Map.of("active", false)).status());
        assertEquals(401, TestHttp.get(base() + "/products", token).status(),
                "deactivated user's session must stop working");
        assertEquals(403, TestHttp.post(base() + "/auth/login", null,
                Map.of("email", "temp-" + suffix + "@mcollection.in", "password", "TempUser!2026", "rememberMe", false)).status());
    }

    @Test
    @Order(72)
    void forgotPasswordDoesNotEnumerate() {
        String email = "reset-" + UUID.randomUUID().toString().substring(0, 8) + "@mcollection.in";
        TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", email, "password", "OldPass!2026", "fullName", "Reset User",
                "roles", List.of("SALES_USER")));
        TestHttp.Response forKnown = TestHttp.post(base() + "/auth/forgot-password", null, Map.of("email", email));
        TestHttp.Response forGhost = TestHttp.post(base() + "/auth/forgot-password", null, Map.of("email", "ghost@mcollection.in"));
        assertEquals(forKnown.status(), forGhost.status(), "identical response regardless of account existence");
        assertEquals(200, forKnown.status());
        // invalid reset token is safely rejected
        assertEquals(400, TestHttp.post(base() + "/auth/reset-password", null,
                Map.of("token", "definitely-invalid", "newPassword", "NewPass!2026x")).status());
    }

    @Test
    @Order(80)
    void apiDocumentationIsExposed() {
        TestHttp.Response openapi = TestHttp.get(base() + "/api-docs", adminToken);
        assertEquals(200, openapi.status(), "OpenAPI JSON must be reachable at /api/v1/api-docs");
        assertTrue(openapi.body().contains("M COLLECTION ERP"));
    }
}
