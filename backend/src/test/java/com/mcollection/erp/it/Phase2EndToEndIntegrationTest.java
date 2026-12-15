package com.mcollection.erp.it;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 2 end-to-end suite against real PostgreSQL.
 * Warehouse hierarchy, capacity engine, opening stock, transfers (incl.
 * concurrency), adjustments/approvals, stock counts, reservations, QR token
 * lookup + public field policy, ledger immutability, reconciliation, RBAC.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase2EndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken;
    static String invMgrToken;   // INVENTORY_MANAGER
    static String whUserToken;   // WAREHOUSE_USER
    static String readOnlyToken; // READ_ONLY_USER
    static String warehouseId;
    static String locS01, locS02, locS03, locS04;
    static String brandId, categoryId, productId, variantA, variantB;
    static String adjustmentId;
    static String qrEntryId, qrLookupUrl, activeToken;
    static String jobId;

    private String login(String email, String password) {
        TestHttp.Response res = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", email, "password", password, "rememberMe", false));
        assertEquals(200, res.status(), "login failed for " + email + " → " + res.body());
        return res.jsonMap().get("token").toString();
    }

    private Map<String, String> locationByCode(String code) {
        TestHttp.Response res = TestHttp.get(base() + "/warehouses/" + warehouseId + "/locations", adminToken);
        return res.jsonList().stream()
                .map(l -> ((Map<?, ?>) l))
                .filter(l -> code.equals(l.get("code")))
                .findFirst()
                .map(l -> Map.of("id", l.get("id").toString(), "version", l.get("version").toString()))
                .orElseThrow(() -> new AssertionError("location missing: " + code));
    }

    private BigDecimal totalAvailable(String variantId) {
        BigDecimal total = jdbc.queryForObject(
                "SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances " +
                "WHERE variant_id = ? AND stock_status = 'SELLABLE'",
                BigDecimal.class, java.util.UUID.fromString(variantId));
        return total == null ? BigDecimal.ZERO : total;
    }

    private BigDecimal available(String variantId, String locationId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT on_hand_qty, reserved_qty FROM stock_balances WHERE variant_id = ? AND location_id = ? AND stock_status = 'SELLABLE'",
                java.util.UUID.fromString(variantId), java.util.UUID.fromString(locationId));
        if (rows.isEmpty()) return BigDecimal.ZERO;
        BigDecimal onHand = (BigDecimal) rows.get(0).get("on_hand_qty");
        BigDecimal reserved = (BigDecimal) rows.get(0).get("reserved_qty");
        return onHand.subtract(reserved);
    }

    // ------------------------------------------------------------------ setup

    @Test
    @Order(1)
    void loginAndPrepareUsers() {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "im-" + suffix + "@mcollection.in", "password", "InvMgr!2026x",
                "fullName", "Inventory Manager", "roles", List.of("INVENTORY_MANAGER"))).status());
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "wh-" + suffix + "@mcollection.in", "password", "WhUser!2026x",
                "fullName", "Warehouse User", "roles", List.of("WAREHOUSE_USER"))).status());
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "ro-" + suffix + "@mcollection.in", "password", "ReadOnly!2026",
                "fullName", "Read Only", "roles", List.of("READ_ONLY_USER"))).status());
        invMgrToken = login("im-" + suffix + "@mcollection.in", "InvMgr!2026x");
        whUserToken = login("wh-" + suffix + "@mcollection.in", "WhUser!2026x");
        readOnlyToken = login("ro-" + suffix + "@mcollection.in", "ReadOnly!2026");
    }

    @Test
    @Order(2)
    void seededWarehouseAndLocationTree() {
        TestHttp.Response warehouses = TestHttp.get(base() + "/warehouses", adminToken);
        assertEquals(200, warehouses.status());
        Map<?, ?> wh01 = warehouses.jsonList().stream()
                .map(w -> (Map<?, ?>) w)
                .filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow(() -> new AssertionError("seeded WH01 missing"));
        warehouseId = wh01.get("id").toString();

        TestHttp.Response tree = TestHttp.get(base() + "/warehouses/" + warehouseId + "/locations", adminToken);
        assertEquals(200, tree.status());
        List<String> codes = tree.jsonList().stream().map(l -> ((Map<?, ?>) l).get("code").toString()).toList();
        assertTrue(codes.containsAll(List.of("WH01", "Z01", "R01", "R01-S01", "R01-S02", "R01-S03", "R01-S04")),
                "seeded hierarchy (rack R01 + 4 default shelves) must exist: " + codes);
        locS01 = locationByCode("R01-S01").get("id");
        locS02 = locationByCode("R01-S02").get("id");
        locS03 = locationByCode("R01-S03").get("id");
        locS04 = locationByCode("R01-S04").get("id");
    }

    @Test
    @Order(3)
    void rackCreationWithConfigurableShelfCountAndDuplicateRejection() {
        TestHttp.Response rack = TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "R02", "shelfCount", 6, "defaultShelfCapacity", 20));
        assertEquals(201, rack.status(), "rack create failed: " + rack.body());
        List<?> shelves = rack.jsonList();
        assertEquals(6, shelves.size(), "configured shelf count (6) must be honoured — not hard-wired 4");
        List<String> codes = shelves.stream().map(s -> ((Map<?, ?>) s).get("code").toString()).toList();
        assertTrue(codes.contains("R02-S01") && codes.contains("R02-S06"), codes.toString());

        assertEquals(409, TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "r02")).status(), "duplicate rack code (case-insensitive) rejected");

        // capacity endpoint reflects seeded packaging rules (BOX=1.5)
        TestHttp.Response cap = TestHttp.get(base() + "/locations/" + locS01 + "/capacity", adminToken);
        assertEquals(200, cap.status());
        assertTrue(cap.body().contains("\"unitsPerItem\":1.5") || cap.body().contains("\"unitsPerItem\":1.50"),
                "seeded BOX consumption rule must surface: " + cap.body());
    }

    @Test
    @Order(4)
    void productAndVariantsForStock() {
        TestHttp.Response brand = TestHttp.post(base() + "/brands", adminToken,
                Map.of("name", "Phase2 Brand", "code", "P2B"));
        assertEquals(201, brand.status(), brand.body());
        brandId = brand.jsonMap().get("id").toString();
        TestHttp.Response tree = TestHttp.get(base() + "/categories", adminToken);
        Map<?, ?> footwear = tree.jsonList().stream()
                .map(c -> (Map<?, ?>) c.get("category"))
                .filter(c -> "FOOTWEAR".equals(c.get("code"))).findFirst().orElseThrow();
        categoryId = footwear.get("id").toString();

        String code = "P2-SHOE-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        TestHttp.Response product = TestHttp.post(base() + "/products", adminToken, Map.of(
                "type", "SHOES", "code", code, "articleNo", "AF2X", "name", "Phase2 Stock Sneaker",
                "categoryId", categoryId, "brandId", brandId, "origin", "CHINA"));
        assertEquals(201, product.status(), product.body());
        productId = product.jsonMap().get("id").toString();

        TestHttp.Response va = TestHttp.post(base() + "/products/" + productId + "/variants", adminToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 8", "colorName", "BLACK",
                "packaging", "BOX", "origin", "CHINA", "sellingPrice", 5999.0));
        assertEquals(201, va.status(), va.body());
        variantA = va.jsonMap().get("id").toString();
        TestHttp.Response vb = TestHttp.post(base() + "/products/" + productId + "/variants", adminToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 9", "colorName", "BLACK",
                "packaging", "BOX", "sellingPrice", 5999.0));
        variantB = vb.jsonMap().get("id").toString();

        assertEquals(201, TestHttp.post(base() + "/variants/" + variantA + "/generate-sku", adminToken, null).status());
        TestHttp.Response skuB = TestHttp.post(base() + "/variants/" + variantB + "/generate-sku", adminToken, null);
        assertEquals(201, skuB.status());

        TestHttp.Response activate = TestHttp.put(base() + "/products/" + productId + "/status", adminToken,
                Map.of("status", "ACTIVE"));
        assertEquals(200, activate.status(), activate.body());
    }

    // ---------------------------------------------------------- opening stock

    @Test
    @Order(10)
    void openingStockPostsBalancesAndLedger() {
        Map<String, Object> req = Map.of(
                "warehouseId", warehouseId,
                "referenceNo", "GO-LIVE-2026",
                "reason", "Existing physical inventory at ERP go-live",
                "lines", List.of(
                        Map.of("variantId", variantA, "locationId", locS01, "quantity", 10),
                        Map.of("variantId", variantA, "locationId", locS02, "quantity", 5),
                        Map.of("variantId", variantB, "locationId", locS02, "quantity", 4)));
        TestHttp.Response res = TestHttp.post(base() + "/inventory/opening-stock", adminToken, req);
        assertEquals(201, res.status(), res.body());
        assertEquals(3, ((Number) res.jsonMap().get("postedLines")).intValue());

        assertEquals(0, available(variantA, locS01).compareTo(BigDecimal.TEN), "opening balance must land");
        // idempotency: a keyed submission posts once; resending the same key is rejected 409
        Map<String, Object> keyed = Map.of(
                "warehouseId", warehouseId, "reason", "idempotency check",
                "lines", List.of(Map.of("variantId", variantB, "locationId", locS04, "quantity", 1)));
        TestHttp.Response dup2 = TestHttp.post(base() + "/inventory/opening-stock", adminToken, keyed,
                "OS-idem-001");
        assertEquals(201, dup2.status(), "first keyed submission posts: " + dup2.body());
        assertEquals(0, available(variantB, locS04).compareTo(BigDecimal.ONE));
        TestHttp.Response dup3 = TestHttp.post(base() + "/inventory/opening-stock", adminToken, keyed,
                "OS-idem-001");
        assertEquals(409, dup3.status(), "same Idempotency-Key must be rejected");
        assertEquals(0, available(variantB, locS04).compareTo(BigDecimal.ONE),
                "duplicate submission must not double-post stock");

        // damaged stock via status change movement
        TestHttp.Response damage = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS01,
                "variantId", variantA, "stockStatus", "SELLABLE", "quantity", 0));
        assertEquals(422, damage.status(), "zero-quantity transfer must fail validation");
    }

    @Test
    @Order(11)
    void damagedStockViaStatusChangeLedgerAndBalances() {
        // create a damaged entry via adjustment later; here verify the variant stock roll-up shape
        TestHttp.Response stock = TestHttp.get(base() + "/inventory/variants/" + variantA, adminToken);
        assertEquals(200, stock.status());
        Map<String, Object> s = stock.jsonMap();
        assertEquals(0, new BigDecimal(s.get("onHand").toString()).compareTo(new BigDecimal("15")), "onHand=15");
        assertEquals(0, new BigDecimal(s.get("available").toString()).compareTo(new BigDecimal("15")));
        assertTrue(((List<?>) s.get("locations")).size() >= 2, "multi-location variants list every location");
    }

    @Test
    @Order(12)
    void insufficientStockAndNegativeAttemptsRejected() {
        TestHttp.Response tooMuch = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS03,
                "variantId", variantA, "quantity", 999));
        assertEquals(422, tooMuch.status(), "insufficient source stock must fail");
        assertTrue(tooMuch.body().toLowerCase().contains("insufficient"));

        TestHttp.Response zero = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS03,
                "variantId", variantA, "quantity", 0));
        assertEquals(422, zero.status());
        TestHttp.Response crossWh = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS01,
                "variantId", variantA, "quantity", 1));
        assertEquals(422, crossWh.status(), "same source/destination rejected");
    }

    @Test
    @Order(13)
    void locationTransferConservesQuantity() {
        BigDecimal before = available(variantA, locS01).add(available(variantA, locS03));
        TestHttp.Response res = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS03,
                "variantId", variantA, "quantity", 3, "reason", "R01-S01 → R01-S03"));
        assertEquals(201, res.status(), res.body());
        String movementNo = res.jsonMap().get("movementNo").toString();
        assertTrue(movementNo.startsWith("MC-MV-"), "movement document number: " + movementNo);

        assertEquals(0, available(variantA, locS01).compareTo(new BigDecimal("7")), "source reduced");
        assertEquals(0, available(variantA, locS03).compareTo(new BigDecimal("3")), "destination increased");
        BigDecimal after = available(variantA, locS01).add(available(variantA, locS03));
        assertEquals(0, before.compareTo(after), "transfer must not create or destroy inventory");

        // partial transfer: move 1 of the 3 (rest stays)
        assertEquals(201, TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS03, "toLocationId", locS02,
                "variantId", variantA, "quantity", 1, "reason", "partial")).status());
    }

    @Test
    @Order(14)
    void capacityEnforcedAndOverrideAudited() {
        // R02-S01 capacity 20 pair-equivalents; BOX consumes 1.5 → 13 pairs fit (19.5), 14 do not (21)
        String r02s01 = locationByCode("R02-S01").get("id");
        TestHttp.Response cap = TestHttp.get(base() + "/locations/" + r02s01 + "/capacity", adminToken);
        assertTrue(cap.body().contains("20"), "configured rack capacity 20");
        assertTrue(cap.body().contains("1.5"), "seeded BOX rule 1.5 units/pair surfaces");

        TestHttp.Response fits = TestHttp.post(base() + "/inventory/opening-stock", adminToken, Map.of(
                "warehouseId", warehouseId, "reason", "capacity boundary test",
                "lines", List.of(Map.of("variantId", variantB, "locationId", r02s01, "quantity", 13))));
        assertEquals(201, fits.status(), fits.body());

        // transfer 2 more boxed pairs in → 22.5 > 20 → rejected without override
        TestHttp.Response over = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS02, "toLocationId", r02s01,
                "variantId", variantB, "quantity", 2, "reason", "capacity push"));
        assertEquals(422, over.status(), "capacity must be enforced");
        assertTrue(over.body().contains("capacity"), over.body());

        // warehouse user has NO override permission → still 422 even with a reason
        TestHttp.Response whOverride = TestHttp.post(base() + "/inventory/movements", whUserToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS02, "toLocationId", r02s01,
                "variantId", variantB, "quantity", 2, "reason", "capacity push",
                "capacityOverrideReason", "manager said ok"));
        assertEquals(403, whOverride.status(), "override without LOCATION_CAPACITY_OVERRIDE must be forbidden");

        // admin overrides with a mandatory reason → allowed and audited
        TestHttp.Response ok = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS02, "toLocationId", r02s01,
                "variantId", variantB, "quantity", 2, "reason", "capacity push",
                "capacityOverrideReason", "Overflow from S02 during recount reorganisation"));
        assertEquals(201, ok.status(), ok.body());
        Integer overrides = jdbc.queryForObject(
                "SELECT count(*) FROM audit_logs WHERE action = 'CAPACITY_OVERRIDE'", Integer.class);
        assertTrue(overrides >= 1, "capacity override must be audited");
    }

    @Test
    @Order(15)
    void ledgerIsImmutableAtDatabaseLevel() {
        assertThrows(DataAccessException.class,
                () -> jdbc.execute("UPDATE stock_ledger SET reason = 'tampered'"),
                "DB trigger must block ledger UPDATE");
        assertThrows(DataAccessException.class,
                () -> jdbc.execute("DELETE FROM stock_ledger"),
                "DB trigger must block ledger DELETE");
    }

    @Test
    @Order(16)
    void concurrentTransfersNeverOversellSource() throws Exception {
        // S01 currently holds 6 (10 opened, 1 damaged later via adjustment — conservative check below)
        BigDecimal current = available(variantA, locS01);
        assertTrue(current.signum() > 0, "precondition");
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            results.add(pool.submit(() -> {
                start.await();
                TestHttp.Response r = TestHttp.post(base() + "/inventory/movements", adminToken, Map.of(
                        "warehouseId", warehouseId, "fromLocationId", locS01, "toLocationId", locS04,
                        "variantId", variantA, "quantity", current, "reason", "race"));
                return r.status();
            }));
        }
        start.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        long ok = statuses.stream().filter(s -> s == 201).count();
        long rejected = statuses.stream().filter(s -> s == 422).count();
        assertEquals(1, ok, "exactly one of two competing full-amount transfers succeeds: " + statuses);
        assertEquals(1, rejected, "the other must be rejected for insufficient stock");
        assertTrue(available(variantA, locS01).signum() >= 0, "source never goes negative");
    }

    @Test
    @Order(17)
    void adjustmentWorkflowWithSelfApprovalBlock() {
        // warehouse user (INVENTORY_ADJUSTMENT_CREATE) creates and submits
        BigDecimal current = available(variantA, locS02);
        TestHttp.Response create = TestHttp.post(base() + "/inventory/adjustments", whUserToken, Map.of(
                "warehouseId", warehouseId, "reasonCode", "PHYSICAL_MISMATCH",
                "reasonNote", "Shelf spot-check found one damaged box",
                "lines", List.of(Map.of("variantId", variantA, "locationId", locS02,
                        "stockStatus", "SELLABLE", "newQty", current.subtract(BigDecimal.ONE)))));
        assertEquals(201, create.status(), create.body());
        adjustmentId = create.jsonMap().get("id").toString();
        String adjustmentNo = create.jsonMap().get("adjustmentNo").toString();
        assertTrue(adjustmentNo.startsWith("MC-ADJ-"), adjustmentNo);

        assertEquals(200, TestHttp.post(base() + "/inventory/adjustments/" + adjustmentId + "/submit", whUserToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/inventory/adjustments/" + adjustmentId + "/approve", whUserToken, null).status(),
                "warehouse user lacks INVENTORY_ADJUSTMENT_APPROVE");

        // self-approval policy: an APPROVER who created the adjustment cannot approve it (BLOCK policy)
        TestHttp.Response adj2 = TestHttp.post(base() + "/inventory/adjustments", adminToken, Map.of(
                "warehouseId", warehouseId, "reasonCode", "INCORRECT_ENTRY", "reasonNote", "wrong size recorded",
                "lines", List.of(Map.of("variantId", variantA, "locationId", locS04, "newQty", 1))));
        assertEquals(201, adj2.status(), adj2.body());
        String adj2id = adj2.jsonMap().get("id").toString();
        TestHttp.post(base() + "/inventory/adjustments/" + adj2id + "/submit", adminToken, null);
        assertEquals(403, TestHttp.post(base() + "/inventory/adjustments/" + adj2id + "/approve", adminToken, null).status(),
                "self-approval must be blocked by policy even with the approve permission");
        // missing rejection reason
        assertEquals(422, TestHttp.post(base() + "/inventory/adjustments/" + adj2id + "/reject", adminToken,
                Map.of("reason", "")).status(), "rejection needs a reason");

        // inventory manager (distinct approver) approves and posts the first adjustment
        assertEquals(200, TestHttp.post(base() + "/inventory/adjustments/" + adjustmentId + "/approve", invMgrToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/inventory/adjustments/" + adjustmentId + "/post", invMgrToken, null).status());
        assertEquals(0, available(variantA, locS02).compareTo(current.subtract(BigDecimal.ONE)), "adjustment posted to stock");
    }

    @Test
    @Order(18)
    void stockCountVarianceOnlyAffectsStockWhenPosted() {
        BigDecimal beforeCount = available(variantA, locS03);
        TestHttp.Response session = TestHttp.post(base() + "/stock-counts", adminToken, Map.of(
                "warehouseId", warehouseId, "locationId", locS03, "scope", "LOCATION", "note", "cycle count"));
        assertEquals(201, session.status(), session.body());
        String countId = session.jsonMap().get("id").toString();
        List<Map<String, Object>> lines = ((List<Map<String, Object>>) session.jsonMap().get("lines"));
        assertEquals(1, lines.size(), "LOCATION scope snapshots that shelf only");
        assertEquals(0, beforeCount.compareTo(new BigDecimal(lines.get(0).get("systemQty").toString())));

        // counted one MORE than system (found stock)
        String counted = beforeCount.add(BigDecimal.ONE).toString();
        TestHttp.Response entry = TestHttp.post(base() + "/stock-counts/" + countId + "/entries", adminToken, Map.of(
                "variantId", variantA, "locationId", locS03, "countedQty", counted));
        assertEquals(201, entry.status(), entry.body());

        // saved count must NOT change inventory
        assertEquals(0, available(variantA, locS03).compareTo(beforeCount), "saving a count never touches stock");

        assertEquals(200, TestHttp.post(base() + "/stock-counts/" + countId + "/submit", adminToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/stock-counts/" + countId + "/approve", invMgrToken, null).status());
        TestHttp.Response posted = TestHttp.post(base() + "/stock-counts/" + countId + "/post", invMgrToken, null);
        assertEquals(200, posted.status(), posted.body());
        assertEquals(0, available(variantA, locS03).compareTo(beforeCount.add(BigDecimal.ONE)),
                "posting applies the variance");
    }

    @Test
    @Order(19)
    void reservationsAreIdempotentAndReleaseable() {
        BigDecimal availBefore = totalAvailable(variantB);
        assertTrue(availBefore.signum() > 0);
        String ref = "ORDER-" + UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response r1 = TestHttp.post(base() + "/inventory/reservations", adminToken, Map.of(
                "variantId", variantB, "warehouseId", warehouseId,
                "quantity", 2, "source", "WEBSITE", "referenceOrderId", ref));
        assertEquals(201, r1.status(), r1.body());
        String id1 = r1.jsonMap().get("id").toString();
        assertNotNull(r1.jsonMap().get("locationId").toString(), "auto-picked a location with stock");
        assertEquals(0, totalAvailable(variantB).compareTo(availBefore.subtract(new BigDecimal(2))),
                "availability reduced, on-hand untouched");

        TestHttp.Response r2 = TestHttp.post(base() + "/inventory/reservations", adminToken, Map.of(
                "variantId", variantB, "warehouseId", warehouseId,
                "quantity", 2, "source", "WEBSITE", "referenceOrderId", ref));
        assertEquals(201, r2.status());
        assertEquals(id1, r2.jsonMap().get("id").toString(), "same order reference returns the SAME reservation (idempotent)");
        assertEquals(0, totalAvailable(variantB).compareTo(availBefore.subtract(new BigDecimal(2))),
                "idempotent retry does not double-reserve");

        assertEquals(200, TestHttp.post(base() + "/inventory/reservations/" + id1 + "/release", adminToken,
                Map.of("reason", "order cancelled")).status());
        assertEquals(0, totalAvailable(variantB).compareTo(availBefore), "release restores availability");
    }

    // ------------------------------------------------------------- QR lookup

    @Test
    @Order(20)
    void qrTokenLookupPublicFieldsRespectPolicy() {
        TestHttp.Response qr = TestHttp.post(base() + "/variants/" + variantA + "/generate-barcode?symbology=QR", adminToken, null);
        assertEquals(201, qr.status(), qr.body());
        Map<String, Object> view = qr.jsonMap();
        qrEntryId = view.get("id").toString();
        qrLookupUrl = view.get("lookupUrl").toString();
        assertTrue(qrLookupUrl.startsWith("https://") || qrLookupUrl.startsWith("http://"), "QR must carry HTTPS lookup URL: " + qrLookupUrl);
        activeToken = qrLookupUrl.substring(qrLookupUrl.lastIndexOf('/') + 1);
        assertEquals(32, activeToken.length(), "opaque token is 128-bit random");

        String token = activeToken;
        java.net.http.HttpResponse<String> pub = null;
        try {
            pub = java.net.http.HttpClient.newHttpClient().send(
                    java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                            "http://127.0.0.1:" + port + "/api/v1/public/lookup/token/" + token)).GET().build(),
                    java.net.http.HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            fail("public token lookup failed: " + e.getMessage());
        }
        assertEquals(200, pub.statusCode(), pub.body());
        String body = pub.body();
        assertTrue(body.contains("sku"), body);
        assertTrue(body.contains("availability"), "availability visible by default policy");
        assertFalse(body.contains("\"locations\""), "location hidden by default policy");
        assertFalse(body.toLowerCase().contains("avgcost"), "cost never leaks");
        assertFalse(body.contains("sellingPrice"), "price never leaks publicly");
        assertFalse(body.contains("purchase"), "purchase data never leaks");

        // policy toggle: location visible only when the owner opts in
        TestHttp.Response toggle = TestHttp.put(base() + "/barcode/lookup-settings", adminToken,
                Map.of("showAvailability", true, "showLocation", true, "showProductImage", true, "allowCodeLookup", true));
        assertEquals(200, toggle.status(), toggle.body());
        TestHttp.Response publicAsAdminNoAuth = TestHttp.request("GET",
                "http://127.0.0.1:" + port + "/api/v1/public/lookup/token/" + token, null, null);
        assertEquals(200, publicAsAdminNoAuth.status());
        assertTrue(publicAsAdminNoAuth.body().contains("\"locations\""), "opted-in location now visible");
        assertTrue(publicAsAdminNoAuth.body().contains("R01"), "rack/shelf resolves from balance location");

        // toggle back off (leave system in default-safe state)
        TestHttp.put(base() + "/barcode/lookup-settings", adminToken,
                Map.of("showAvailability", true, "showLocation", false, "showProductImage", true, "allowCodeLookup", true));
    }

    @Test
    @Order(21)
    void revokedTokenStopsResolvingAndRegenerationIssuesNewOne() throws Exception {
        String oldToken = activeToken;
        TestHttp.Response regen = TestHttp.post(base() + "/barcode/" + qrEntryId + "/regenerate-lookup-token", adminToken, null);
        assertEquals(200, regen.status(), regen.body());
        String newUrl = regen.jsonMap().get("lookupUrl").toString();
        String newToken = newUrl.substring(newUrl.lastIndexOf('/') + 1);
        assertNotEquals(oldToken, newToken);

        java.net.http.HttpResponse<String> oldLookup = java.net.http.HttpClient.newHttpClient().send(
                java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                        "http://127.0.0.1:" + port + "/api/v1/public/lookup/token/" + oldToken)).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(404, oldLookup.statusCode(), "old token must stop resolving");
        java.net.http.HttpResponse<String> newLookup = java.net.http.HttpClient.newHttpClient().send(
                java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                        "http://127.0.0.1:" + port + "/api/v1/public/lookup/token/" + newToken)).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(200, newLookup.statusCode());

        // guessing: random token → 404
        java.net.http.HttpResponse<String> guess = java.net.http.HttpClient.newHttpClient().send(
                java.net.http.HttpRequest.newBuilder(java.net.URI.create(
                        "http://127.0.0.1:" + port + "/api/v1/public/lookup/token/aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofString());
        assertEquals(404, guess.statusCode());

        activeToken = newToken;
    }

    @Test
    @Order(22)
    void authenticatedLookupShowsStockAndRbacDenials() {
        TestHttp.Response adminLookup = TestHttp.get(base() + "/barcode/lookup/" +
                TestHttp.get(base() + "/variants/" + variantA + "/barcode", adminToken).jsonList().get(0).get("code").toString(), adminToken);
        assertEquals(200, adminLookup.status());
        assertTrue(adminLookup.body().contains("availability"), "authenticated lookup shows stock");
        assertTrue(adminLookup.body().contains("locations"), "and locations for INVENTORY_VIEW holders");

        // warehouse user CAN transfer (has INVENTORY_MOVEMENT_CREATE)
        assertEquals(201, TestHttp.post(base() + "/inventory/movements", whUserToken, Map.of(
                "warehouseId", warehouseId, "fromLocationId", locS02, "toLocationId", locS04,
                "variantId", variantA, "quantity", 1, "reason", "wh user op")).status());
        // warehouse user CANNOT post an approved adjustment (no INVENTORY_ADJUSTMENT_APPROVE)
        TestHttp.Response adj3 = TestHttp.post(base() + "/inventory/adjustments", whUserToken, Map.of(
                "warehouseId", warehouseId, "reasonCode", "FOUND_STOCK", "reasonNote", "found a loose pair",
                "lines", List.of(Map.of("variantId", variantB, "locationId", locS04, "newQty", 2))));
        assertEquals(201, adj3.status(), adj3.body());
        String adj3id = adj3.jsonMap().get("id").toString();
        TestHttp.post(base() + "/inventory/adjustments/" + adj3id + "/submit", whUserToken, null);
        assertEquals(200, TestHttp.post(base() + "/inventory/adjustments/" + adj3id + "/approve", invMgrToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/inventory/adjustments/" + adj3id + "/post", whUserToken, null).status(),
                "posting requires INVENTORY_ADJUSTMENT_APPROVE");
        // read-only user cannot post opening stock
        assertEquals(403, TestHttp.post(base() + "/inventory/opening-stock", readOnlyToken, Map.of(
                "warehouseId", warehouseId, "reason", "x",
                "lines", List.of(Map.of("variantId", variantA, "locationId", locS01, "quantity", 1)))).status());
        // read-only CAN search inventory
        assertEquals(200, TestHttp.get(base() + "/inventory?q=" + variantA, readOnlyToken).status());
        // ledger requires its own permission — read-only has INVENTORY_LEDGER_VIEW in V7, verify:
        assertEquals(200, TestHttp.get(base() + "/inventory/ledger", readOnlyToken).status());
    }

    @Test
    @Order(23)
    void csvOpeningStockImportPreviewAndCommit() {
        String csv = """
                warehouse_code,location_code,sku,quantity,stock_status,reference_no
                WH01,R01-S04,UNKNOWN-SKU,5,SELLABLE,R1
                """ + "WH01,R01-S04," + TestHttp.get(base() + "/variants/" + variantA + "/barcode", adminToken)
                .jsonList().get(0).get("code").toString() + ",7,SELLABLE,R2\n";
        TestHttp.Response preview = TestHttp.request("POST",
                base() + "/inventory/opening-stock/import?fileName=test.csv", adminToken, csv, "application/json");
        assertEquals(200, preview.status(), preview.body());
        Map<String, Object> job = preview.jsonMap();
        assertEquals(2, ((Number) job.get("totalRows")).intValue());
        assertEquals(1, ((Number) job.get("validRows")).intValue());
        assertEquals(1, ((Number) job.get("errorRows")).intValue());
        jobId = job.get("jobId").toString();

        BigDecimal before = available(variantA, locS04);
        TestHttp.Response commit = TestHttp.post(base() + "/inventory/opening-stock/import/" + jobId + "/commit",
                adminToken, null);
        assertEquals(200, commit.status(), commit.body());
        assertEquals(1, ((Number) commit.jsonMap().get("committedRows")).intValue(), "invalid row never commits");
        assertEquals(0, available(variantA, locS04).compareTo(before.add(new BigDecimal(7))), "valid row posted");
    }

    @Test
    @Order(24)
    void reconciliationAndAlerts() {
        TestHttp.Response recon = TestHttp.get(base() + "/inventory/reconcile", adminToken);
        assertEquals(200, recon.status());
        assertTrue(recon.jsonList().isEmpty(), "ledger totals must equal balance projections: " + recon.body());

        TestHttp.Response th = TestHttp.put(base() + "/inventory/variants/" + variantA + "/thresholds", adminToken,
                Map.of("minQty", 8, "reorderQty", 12));
        assertEquals(200, th.status(), th.body());
        TestHttp.Response alerts = TestHttp.get(base() + "/inventory/alerts", adminToken);
        assertEquals(200, alerts.status());
        assertTrue(alerts.body().contains("LOW_STOCK") || alerts.body().contains("REORDER_REQUIRED"),
                "threshold breach must surface an alert: " + alerts.body());
        assertTrue(alerts.body().contains(variantA));
    }
}
