package com.mcollection.erp.it;

import com.mcollection.erp.integrations.ChannelConnector;
import com.mcollection.erp.integrations.SalesChannel;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 6 end-to-end suite — channels, credentials, mappings, channel pricing,
 * allocations, honest inventory sync, order import + duplicate protection,
 * signed webhooks (exactly-once, signature/replay rejection), payment/return
 * sync, cancellation, jobs + backoff + dead-letter, dashboard, RBAC.
 * A test-only SHOPIFY connector (registered only in this test context)
 * stands in for external platforms; production claims remain NEEDS CREDENTIALS.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase6IntegrationEndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    /**
     * TEST-ONLY SHOPIFY connector — a mock external API used exclusively by
     * automated tests (brief §22). It is never registered in production code,
     * so production SHOPIFY channels stay NEEDS CREDENTIALS.
     */
    @org.springframework.boot.test.context.TestConfiguration
    static class MockConnectorConfig {
        @org.springframework.context.annotation.Bean
        ChannelConnector shopifyMockConnector() {
            return new ChannelConnector() {
                @Override public String channelType() { return "SHOPIFY"; }
                @Override public java.util.Set<String> capabilities() {
                    return java.util.Set.of("authenticate", "testConnection");
                }
                @Override public ConnectorResult authenticate(SalesChannel c, String credential) {
                    if (credential == null || credential.length() < 16) {
                        return ConnectorResult.failed("authenticate", "API key must be at least 16 characters");
                    }
                    return ConnectorResult.success("authenticate", "API key accepted (mock)");
                }
                @Override public ConnectorResult testConnection(SalesChannel c, String credential) {
                    var a = authenticate(c, credential);
                    return a.isSuccess()
                            ? ConnectorResult.success("testConnection", "Mock Shopify connection OK")
                            : a;
                }
            };
        }
    }

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken, intToken, viewerToken;
    static String websiteId, shopifyId;
    static final String HMAC_SECRET = "mc-website-hmac-secret-2026";
    static String variantA, variantB, variantC; // C = low stock for overselling
    static String locShelf1;
    static String mappedOrderId;
    static int webhookSeq = 0;

    private String login(String email, String password) {
        TestHttp.Response res = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", email, "password", password, "rememberMe", false));
        assertEquals(200, res.status(), res.body());
        return res.jsonMap().get("token").toString();
    }

    private String hmac(String timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HMAC_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] out = mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : out) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, Object> webhook(String channelCode, String type, Map<String, Object> payload) {
        String body;
        try {
            body = new tools.jackson.databind.ObjectMapper().writeValueAsString(payload);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        // Jackson 3 is on the classpath; but tests may use any serializer — build JSON manually is risky,
        // so use the server-side ObjectMapper equivalent via simple string building for stability:
        return webhookRaw(channelCode, type, body);
    }

    private Map<String, Object> webhookRaw(String channelCode, String type, String body) {
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        String sig = hmac(ts, body);
        webhookSeq++;
        TestHttp.Response res = TestHttp.postRaw(base() + "/public/webhooks/" + channelCode + "/events",
                Map.of("X-MC-Event-Id", "evt-" + webhookSeq + "-" + UUID.randomUUID().toString().substring(0, 8),
                        "X-MC-Event-Type", type,
                        "X-MC-Signature", sig,
                        "X-MC-Timestamp", ts), body);
        assertEquals(200, res.status(), res.body());
        return res.jsonMap();
    }

    private BigDecimal sellable(String variantId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'SELLABLE'
                """, BigDecimal.class, UUID.fromString(variantId));
        return v == null ? BigDecimal.ZERO : v;
    }

    private BigDecimal onHand(String variantId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'SELLABLE'
                """, BigDecimal.class, UUID.fromString(variantId));
        return v == null ? BigDecimal.ZERO : v;
    }

    // ------------------------------------------------------------- setup

    @Test
    @Order(1)
    void loginAndUsers() {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "int6-" + suffix + "@mcollection.in", "password", "IntMgr6!2026x",
                "fullName", "Ivy Integrations", "roles", List.of("INTEGRATION_MANAGER"))).status());
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "intview6-" + suffix + "@mcollection.in", "password", "IntView6!2026",
                "fullName", "Vera Viewer", "roles", List.of("INVENTORY_MANAGER"))).status());
        intToken = login("int6-" + suffix + "@mcollection.in", "IntMgr6!2026x");
        viewerToken = login("intview6-" + suffix + "@mcollection.in", "IntView6!2026");
    }

    @Test
    @Order(2)
    void channelsCreated() {
        TestHttp.Response web = TestHttp.post(base() + "/integrations/channels", adminToken, Map.of(
                "code", "WEBSITE-P6", "name", "M COLLECTION Website", "channelType", "WEBSITE",
                "authMethod", "HMAC_WEBHOOK",
                "syncConfig", Map.of("orderImport", Map.of("autoReserve", true))));
        assertEquals(201, web.status(), web.body());
        websiteId = web.jsonMap().get("id").toString();
        assertEquals("NOT_CONNECTED", web.jsonMap().get("connectionStatus"));

        TestHttp.Response shop = TestHttp.post(base() + "/integrations/channels", adminToken, Map.of(
                "code", "SHOPIFY-P6", "name", "Shopify Store", "channelType", "SHOPIFY",
                "authMethod", "API_KEY"));
        assertEquals(201, shop.status(), shop.body());
        shopifyId = shop.jsonMap().get("id").toString();

        // duplicate channel code → 409
        assertEquals(409, TestHttp.post(base() + "/integrations/channels", adminToken, Map.of(
                "code", "website-p6", "name", "Dup", "channelType", "WEBSITE",
                "authMethod", "HMAC_WEBHOOK")).status());
    }

    @Test
    @Order(3)
    void credentialsStored_neverExposed() {
        TestHttp.Response set = TestHttp.post(base() + "/integrations/channels/" + websiteId
                + "/credentials", adminToken, Map.of("kind", "HMAC_SECRET", "secret", HMAC_SECRET));
        assertEquals(200, set.status(), set.body());
        assertFalse(set.body().contains(HMAC_SECRET), "secret must never be echoed");

        TestHttp.Response view = TestHttp.get(base() + "/integrations/channels/" + websiteId, adminToken);
        assertEquals(200, view.status());
        assertFalse(view.body().contains(HMAC_SECRET), "channel response must never contain the secret");

        // viewer lacks CREDENTIAL_MANAGE
        assertEquals(403, TestHttp.post(base() + "/integrations/channels/" + websiteId
                + "/credentials", viewerToken, Map.of("kind", "HMAC_SECRET", "secret", "x")).status());
    }

    @Test
    @Order(4)
    void connectionTest_honest() {
        TestHttp.Response ok = TestHttp.post(base() + "/integrations/channels/" + websiteId + "/test",
                adminToken, null);
        assertEquals(200, ok.status(), ok.body());
        assertEquals("CONNECTED", ok.jsonMap().get("status"));

        // invalid credential → AUTHENTICATION_FAILED (no fake success)
        TestHttp.post(base() + "/integrations/channels/" + shopifyId + "/credentials", adminToken,
                Map.of("kind", "API_KEY", "secret", "short"));
        TestHttp.Response bad = TestHttp.post(base() + "/integrations/channels/" + shopifyId + "/test",
                adminToken, null);
        assertEquals("AUTHENTICATION_FAILED", bad.jsonMap().get("status"), bad.body());
    }

    @Test
    @Order(5)
    void variantsAndStock() {
        String categoryId = TestHttp.get(base() + "/categories", adminToken).jsonList().stream()
                .map(c -> (Map<?, ?>) c.get("category"))
                .filter(c -> "FOOTWEAR".equals(c.get("code"))).findFirst()
                .map(c -> c.get("id").toString()).orElseThrow();
        record Spec(String prefix, String name, double price, String size) {}
        List<Spec> specs = List.of(new Spec("P6A", "P6 Runner A", 500.0, "UK 8"),
                new Spec("P6B", "P6 Runner B", 400.0, "UK 9"),
                new Spec("P6C", "P6 Runner C", 300.0, "UK 10"));
        List<String> ids = new java.util.ArrayList<>();
        for (Spec s : specs) {
            String code = s.prefix() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
            String pid = TestHttp.post(base() + "/products", adminToken, Map.of(
                    "type", "SHOES", "code", code, "articleNo", s.prefix() + "-ART",
                    "name", s.name(), "categoryId", categoryId, "origin", "INDIA"))
                    .jsonMap().get("id").toString();
            String vid = TestHttp.post(base() + "/products/" + pid + "/variants", adminToken, Map.of(
                    "sizeSystem", "UK", "sizeValue", s.size(), "colorName", "BLACK",
                    "packaging", "WITHOUT_BOX", "sellingPrice", s.price()))
                    .jsonMap().get("id").toString();
            assertEquals(201, TestHttp.post(base() + "/variants/" + vid + "/generate-sku", adminToken, null).status());
            assertEquals(200, TestHttp.put(base() + "/products/" + pid + "/status", adminToken,
                    Map.of("status", "ACTIVE")).status());
            ids.add(vid);
        }
        variantA = ids.get(0);
        variantB = ids.get(1);
        variantC = ids.get(2);

        String warehouseId = ((Map<?, ?>) TestHttp.get(base() + "/warehouses", adminToken).jsonList()
                .stream().map(w -> (Map<?, ?>) w).filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow()).get("id").toString();
        TestHttp.Response rack = TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "R07", "shelfCount", 1, "defaultShelfCapacity", 400));
        assertEquals(201, rack.status(), rack.body());
        locShelf1 = ((List<?>) rack.jsonList()).stream().map(l -> (Map<?, ?>) l)
                .findFirst().map(l -> l.get("id").toString()).orElseThrow();
        assertEquals(201, TestHttp.post(base() + "/inventory/opening-stock", adminToken, Map.of(
                "warehouseId", warehouseId, "referenceNo", "P6-GO-LIVE",
                "reason", "Phase 6 test stock",
                "lines", List.of(
                        Map.of("variantId", variantA, "locationId", locShelf1, "quantity", 60),
                        Map.of("variantId", variantB, "locationId", locShelf1, "quantity", 60),
                        Map.of("variantId", variantC, "locationId", locShelf1, "quantity", 1)))).status());
    }

    @Test
    @Order(6)
    void variantMapping() {
        String skuA = jdbc.queryForObject("SELECT sku FROM product_variants WHERE id = ?::uuid",
                String.class, UUID.fromString(variantA));
        TestHttp.Response m = TestHttp.post(base() + "/integrations/channels/" + websiteId + "/products/map",
                adminToken, Map.of("externalSku", "WEB-A-001", "variantId", variantA,
                        "externalProductId", "WEB-P-1"));
        assertEquals(201, m.status(), m.body());
        assertEquals("MAPPED", m.jsonMap().get("status"));
        assertEquals(skuA, m.jsonMap().get("sku"));

        // unmapped SKU detection happens at import (scenario 9); mapping to a bogus variant rejected
        assertEquals(422, TestHttp.post(base() + "/integrations/channels/" + websiteId + "/products/map",
                adminToken, Map.of("externalSku", "WEB-X", "variantId",
                        UUID.randomUUID().toString())).status());
    }

    @Test
    @Order(7)
    void channelPricing() {
        TestHttp.Response rule = TestHttp.post(base() + "/integrations/channels/" + websiteId + "/prices",
                adminToken, Map.of("variantId", variantA, "price", 380, "minPrice", 300,
                        "effectiveFrom", "2026-01-01"));
        assertEquals(201, rule.status(), rule.body());
        TestHttp.Response resolved = TestHttp.get(base() + "/integrations/channels/" + websiteId
                + "/prices/resolve?variantId=" + variantA, adminToken);
        assertEquals(0, new BigDecimal("380.0000")
                .compareTo(new BigDecimal(resolved.jsonMap().get("unitPrice").toString())));
        assertEquals("CHANNEL_RULE:WEBSITE-P6", resolved.jsonMap().get("source"));
        // below min price rejected
        assertEquals(422, TestHttp.post(base() + "/integrations/channels/" + websiteId + "/prices",
                adminToken, Map.of("variantId", variantA, "price", 100, "minPrice", 300,
                        "effectiveFrom", "2026-01-01")).status());
    }

    @Test
    @Order(8)
    void allocations_andAvailability() {
        assertEquals(201, TestHttp.post(base() + "/integrations/channels/" + websiteId + "/inventory",
                adminToken, Map.of("variantId", variantA, "warehouseId", warehouseId(),
                        "mode", "ALL_AVAILABLE", "safetyStock", 2)).status());
        assertEquals(201, TestHttp.post(base() + "/integrations/channels/" + shopifyId + "/inventory",
                adminToken, Map.of("variantId", variantA, "warehouseId", warehouseId(),
                        "mode", "FIXED", "allocationQty", 5)).status());

        // website: physical 60 − safety 2 − other FIXED 5 = 53
        TestHttp.Response avail = TestHttp.get(base() + "/integrations/channels/" + websiteId
                + "/inventory/available?variantId=" + variantA, adminToken);
        assertEquals(200, avail.status(), avail.body());
        assertEquals(53, ((Number) avail.jsonMap().get("channelAvailable")).intValue(), avail.body());
        // shopify: capped at its FIXED 5
        TestHttp.Response availShop = TestHttp.get(base() + "/integrations/channels/" + shopifyId
                + "/inventory/available?variantId=" + variantA, adminToken);
        assertEquals(5, ((Number) availShop.jsonMap().get("channelAvailable")).intValue());

        // no allocation configured for B on website → availability refuses honestly
        assertEquals(422, TestHttp.get(base() + "/integrations/channels/" + websiteId
                + "/inventory/available?variantId=" + variantB, adminToken).status());
    }

    private String warehouseId() {
        return ((Map<?, ?>) TestHttp.get(base() + "/warehouses", adminToken).jsonList()
                .stream().map(w -> (Map<?, ?>) w).filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow()).get("id").toString();
    }

    @Test
    @Order(9)
    void inventorySync_honest() {
        TestHttp.Response sync = TestHttp.post(base() + "/integrations/channels/" + websiteId
                + "/inventory/sync", adminToken, null);
        assertEquals(200, sync.status(), sync.body());
        // GenericWebhook connector cannot push stock — recorded honestly, never faked
        assertEquals(0, ((Number) sync.jsonMap().get("sent")).intValue());
        assertTrue(((Number) sync.jsonMap().get("skipped")).intValue() >= 1, sync.body());
        TestHttp.Response logs = TestHttp.get(base() + "/integrations/inventory/logs?result=SKIPPED_UNSUPPORTED",
                adminToken);
        assertTrue(logs.body().contains("SKIPPED_UNSUPPORTED"));
    }

    @Test
    @Order(10)
    void orderImport_mappingAndDuplicates() {
        // unmapped line → SYNC_ERROR, no stock movement
        String badOrder = "EXT-BAD-" + UUID.randomUUID().toString().substring(0, 8);
        BigDecimal onHandBefore = onHand(variantA);
        TestHttp.Response bad = TestHttp.post(base() + "/integrations/orders?channelId=" + websiteId,
                adminToken, Map.of(
                        "externalOrderId", badOrder, "externalOrderNo", badOrder,
                        "customerName", "Bad Order", "totalAmount", 500,
                        "externalPaymentStatus", "PENDING",
                        "items", List.of(Map.of("externalSku", "UNKNOWN-SKU-1", "qty", 1,
                                "unitPrice", 500))));
        assertEquals(200, bad.status(), bad.body());
        String badId = bad.jsonMap().get("orderId").toString();
        TestHttp.Response badView = TestHttp.get(base() + "/integrations/orders/" + badId, adminToken);
        assertEquals("SYNC_ERROR", badView.jsonMap().get("status"), badView.body());
        assertEquals(0, onHandBefore.compareTo(onHand(variantA)), "unmapped import must not move stock");

        // fully mapped order → IMPORTED + reserved (autoReserve policy on the website channel)
        String extOrder = "EXT-OK-" + UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response ok = TestHttp.post(base() + "/integrations/orders?channelId=" + websiteId,
                adminToken, Map.of(
                        "externalOrderId", extOrder, "externalOrderNo", extOrder,
                        "customerName", "Web Shopper", "customerMobile", "9900000001",
                        "subtotal", 380, "totalAmount", 380, "paymentMethod", "UPI",
                        "externalPaymentStatus", "CAPTURED", "externalStatus", "PAID",
                        "items", List.of(Map.of("externalSku", "WEB-A-001", "qty", 2,
                                "unitPrice", 380))));
        assertEquals(200, ok.status(), ok.body());
        mappedOrderId = ok.jsonMap().get("orderId").toString();
        TestHttp.Response view = TestHttp.get(base() + "/integrations/orders/" + mappedOrderId, adminToken);
        assertEquals("IMPORTED", view.jsonMap().get("status"), view.body());
        assertNotNull(view.jsonMap().get("reservationId"), "autoReserve should reserve mapped orders");
        BigDecimal reservedAfterImport = jdbc.queryForObject("""
                SELECT COALESCE(SUM(reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid""", BigDecimal.class, UUID.fromString(variantA));
        assertEquals(0, new BigDecimal("2").compareTo(reservedAfterImport),
                "reserved_qty raised by exactly the imported quantity");

        // duplicate import → 409, second stock deduction impossible
        TestHttp.Response dup = TestHttp.post(base() + "/integrations/orders?channelId=" + websiteId,
                adminToken, Map.of(
                        "externalOrderId", extOrder, "externalOrderNo", extOrder,
                        "customerName", "Web Shopper", "totalAmount", 380,
                        "items", List.of(Map.of("externalSku", "WEB-A-001", "qty", 2,
                                "unitPrice", 380))));
        assertEquals(409, dup.status(), dup.body());
    }

    @Test
    @Order(11)
    void webhookOrderCreated_exactlyOnce() {
        String extId = "WEBHOOK-" + UUID.randomUUID().toString().substring(0, 8);
        Map<String, Object> payload = Map.of(
                "order", Map.of(
                        "externalOrderId", extId, "externalOrderNo", extId,
                        "customerName", "Hooked Buyer", "paymentStatus", "CAPTURED",
                        "totalAmount", 380,
                        "items", List.of(Map.of("externalSku", "WEB-A-001", "qty", 1,
                                "unitPrice", 380))));
        Map<String, Object> r1 = webhook("WEBSITE-P6", "order.created", payload);
        assertEquals("PROCESSED", r1.get("status"), r1.toString());
        // exactly once: same event id again → duplicate, no second order/reservation
        String eventId = r1.get("eventId").toString();
        Map<String, Object> r2 = webhookReplaySameId("WEBSITE-P6", eventId, payload);
        assertEquals(Boolean.TRUE, r2.get("duplicate"), r2.toString());
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM external_orders WHERE external_order_id = ?", Integer.class, extId);
        assertEquals(1, count, "exactly one ERP order per external order");
    }

    private Map<String, Object> webhookReplaySameId(String channelCode, String eventId,
                                                    Map<String, Object> payload) {
        String body;
        try {
            body = new tools.jackson.databind.ObjectMapper().writeValueAsString(payload);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        TestHttp.Response res = TestHttp.postRaw(base() + "/public/webhooks/" + channelCode + "/events",
                Map.of("X-MC-Event-Id", eventId, "X-MC-Event-Type", "order.created",
                        "X-MC-Signature", hmac(ts, body), "X-MC-Timestamp", ts), body);
        assertEquals(202, res.status(), res.body());
        return res.jsonMap();
    }

    @Test
    @Order(12)
    void webhookSecurity() {
        String body = "{\"order\":{\"externalOrderId\":\"SEC-1\",\"items\":[]}}";
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        // invalid signature
        TestHttp.Response bad = TestHttp.postRaw(base() + "/public/webhooks/WEBSITE-P6/events",
                Map.of("X-MC-Event-Id", "evt-bad-" + UUID.randomUUID().toString().substring(0, 6),
                        "X-MC-Event-Type", "order.created",
                        "X-MC-Signature", "deadbeef", "X-MC-Timestamp", ts), body);
        assertEquals(422, bad.status(), bad.body());
        assertTrue(bad.body().contains("signature") || bad.body().contains("Signature"), bad.body());
        // stale timestamp (replay window) → rejected even with a valid signature
        String oldTs = String.valueOf(System.currentTimeMillis() / 1000 - 3600);
        TestHttp.Response stale = TestHttp.postRaw(base() + "/public/webhooks/WEBSITE-P6/events",
                Map.of("X-MC-Event-Id", "evt-stale-" + UUID.randomUUID().toString().substring(0, 6),
                        "X-MC-Event-Type", "order.created",
                        "X-MC-Signature", hmac(oldTs, body), "X-MC-Timestamp", oldTs), body);
        assertEquals(422, stale.status(), stale.body());
    }

    @Test
    @Order(13)
    void webhookPaymentAndCancel() {
        // find the webhook-imported order
        String extId = jdbc.queryForObject("""
                SELECT external_order_id FROM external_orders
                WHERE channel_id = ?::uuid AND external_order_id LIKE 'WEBHOOK-%'
                ORDER BY imported_at DESC LIMIT 1""", String.class, UUID.fromString(websiteId));
        String orderId = jdbc.queryForObject(
                "SELECT id::text FROM external_orders WHERE external_order_id = ?", String.class, extId);
        BigDecimal reservedBefore = jdbc.queryForObject("""
                SELECT COALESCE(SUM(reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid""", BigDecimal.class, UUID.fromString(variantA));

        // payment update via webhook
        webhook("WEBSITE-P6", "payment.updated", Map.of(
                "order", Map.of("externalOrderId", extId),
                "paymentStatus", "REFUNDED", "transactionId", extId + "-RF1", "amount", 380));
        List<?> pays = TestHttp.get(base() + "/integrations/orders/" + orderId + "/payments", adminToken)
                .jsonList();
        assertTrue(pays.stream().anyMatch(p -> ((Map<?, ?>) p).get("externalStatus").equals("REFUNDED")),
                "external payment status preserved");

        // cancellation via webhook releases reservations
        webhook("WEBSITE-P6", "order.cancelled", Map.of(
                "order", Map.of("externalOrderId", extId), "reason", "Customer changed mind"));
        TestHttp.Response after = TestHttp.get(base() + "/integrations/orders/" + orderId, adminToken);
        assertEquals("CANCELLED", after.jsonMap().get("status"), after.body());
        BigDecimal reservedAfter = jdbc.queryForObject("""
                SELECT COALESCE(SUM(reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid""", BigDecimal.class, UUID.fromString(variantA));
        assertEquals(0, reservedBefore.subtract(reservedAfter).compareTo(
                reservedBefore.signum() == 0 ? BigDecimal.ZERO : new BigDecimal("1")),
                "reservation released exactly once");
    }

    @Test
    @Order(14)
    void returnsAndRefunds() {
        String extId = jdbc.queryForObject("""
                SELECT external_order_id FROM external_orders
                WHERE channel_id = ?::uuid AND external_order_id LIKE 'WEBHOOK-%'
                ORDER BY imported_at DESC LIMIT 1""", String.class, UUID.fromString(websiteId));
        String orderId = jdbc.queryForObject(
                "SELECT id::text FROM external_orders WHERE external_order_id = ?", String.class, extId);
        String retId = "RET-" + UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response ret = TestHttp.post(base() + "/integrations/orders/returns?channelId="
                + websiteId, adminToken, Map.of("externalReturnId", retId, "orderId", orderId,
                "status", "REQUESTED", "refundAmount", 380, "externalStatus", "RETURN_REQUESTED"));
        assertEquals(200, ret.status(), ret.body());
        assertEquals(409, TestHttp.post(base() + "/integrations/orders/returns?channelId="
                + websiteId, adminToken, Map.of("externalReturnId", retId, "orderId", orderId,
                "status", "REQUESTED")).status(), "duplicate return reference rejected");
        // refund recorded once
        assertEquals(200, TestHttp.post(base() + "/integrations/orders/" + orderId + "/refunds",
                adminToken, Map.of("refundReference", retId + "-RF", "amount", 380,
                        "externalStatus", "REFUND_PROCESSING")).status());
        assertEquals(409, TestHttp.post(base() + "/integrations/orders/" + orderId + "/refunds",
                adminToken, Map.of("refundReference", retId + "-RF", "amount", 380,
                        "externalStatus", "REFUND_PROCESSING")).status());
    }

    @Test
    @Order(15)
    void oversellingPrevented() {
        // map C (1 unit in stock) and import two orders racing for it
        TestHttp.post(base() + "/integrations/channels/" + websiteId + "/inventory", adminToken,
                Map.of("variantId", variantC, "warehouseId", warehouseId(),
                        "mode", "ALL_AVAILABLE", "safetyStock", 0));
        String skuC = jdbc.queryForObject("SELECT sku FROM product_variants WHERE id = ?::uuid",
                String.class, UUID.fromString(variantC));
        TestHttp.post(base() + "/integrations/channels/" + websiteId + "/products/map", adminToken,
                Map.of("externalSku", "WEB-C-001", "variantId", variantC));

        String o1 = "RACE-" + UUID.randomUUID().toString().substring(0, 8);
        String o2 = "RACE-" + UUID.randomUUID().toString().substring(0, 8);
        TestHttp.Response r1 = TestHttp.post(base() + "/integrations/orders?channelId=" + websiteId,
                adminToken, Map.of("externalOrderId", o1, "externalOrderNo", o1,
                        "customerName", "Racer 1", "totalAmount", 300,
                        "items", List.of(Map.of("externalSku", "WEB-C-001", "qty", 1, "unitPrice", 300))));
        TestHttp.Response r2 = TestHttp.post(base() + "/integrations/orders?channelId=" + websiteId,
                adminToken, Map.of("externalOrderId", o2, "externalOrderNo", o2,
                        "customerName", "Racer 2", "totalAmount", 300,
                        "items", List.of(Map.of("externalSku", "WEB-C-001", "qty", 1, "unitPrice", 300))));
        // exactly one reserved; the other parks in PENDING_CONFIRMATION honestly
        String s1 = TestHttp.get(base() + "/integrations/orders/" + r1.jsonMap().get("orderId"), adminToken)
                .jsonMap().get("status").toString();
        String s2 = TestHttp.get(base() + "/integrations/orders/" + r2.jsonMap().get("orderId"), adminToken)
                .jsonMap().get("status").toString();
        assertTrue(s1.equals("IMPORTED") && s2.equals("PENDING_CONFIRMATION")
                        || s2.equals("IMPORTED") && s1.equals("PENDING_CONFIRMATION"),
                "exactly one of two racing orders may reserve: " + s1 + " / " + s2);
        BigDecimal reserved = jdbc.queryForObject("""
                SELECT COALESCE(SUM(reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid""", BigDecimal.class, UUID.fromString(variantC));
        assertEquals(0, new BigDecimal("1").compareTo(reserved), "never reserve more than stock");
    }

    @Test
    @Order(16)
    void syncJobs_lifecycle() {
        // INVENTORY_SYNC job for the website channel → runs SUCCESS
        TestHttp.Response job = TestHttp.post(base() + "/integrations/jobs?channelId=" + websiteId,
                adminToken, Map.of("jobType", "INVENTORY_SYNC", "maxAttempts", 2));
        assertEquals(200, job.status(), job.body());
        String jobId = job.jsonMap().get("jobId").toString();
        TestHttp.Response run = TestHttp.post(base() + "/integrations/jobs/" + jobId + "/run", adminToken, null);
        assertEquals("SUCCESS", run.jsonMap().get("status"), run.body());

        // pull job without a connector → honest failure, retried with backoff, then dead-letter
        TestHttp.Response pull = TestHttp.post(base() + "/integrations/jobs?channelId=" + shopifyId,
                adminToken, Map.of("jobType", "ORDER_IMPORT", "maxAttempts", 2));
        String pullId = pull.jsonMap().get("jobId").toString();
        TestHttp.Response failed = TestHttp.post(base() + "/integrations/jobs/" + pullId + "/run", adminToken, null);
        assertEquals("PENDING", failed.jsonMap().get("status"), "attempt 1 → backoff");
        assertTrue(((Number) failed.jsonMap().get("attempts")).intValue() == 1);
        TestHttp.post(base() + "/integrations/jobs/" + pullId + "/run", adminToken, null);
        TestHttp.Response dead = TestHttp.post(base() + "/integrations/jobs/" + pullId + "/run", adminToken, null);
        assertEquals("DEAD_LETTER", dead.jsonMap().get("status"), dead.body());
        // manual recovery resets the schedule
        TestHttp.Response retried = TestHttp.post(base() + "/integrations/jobs/" + pullId + "/retry",
                adminToken, null);
        assertEquals("PENDING", retried.jsonMap().get("status"));
        assertEquals(0, ((Number) retried.jsonMap().get("attempts")).intValue());
    }

    @Test
    @Order(17)
    void dashboardAndErrors_realData() {
        TestHttp.Response dash = TestHttp.get(base() + "/integrations/dashboard", adminToken);
        assertEquals(200, dash.status(), dash.body());
        assertTrue(dash.body().contains("CONNECTED"), dash.body());
        // errors from unmapped SKU + dead-letter exist as real records
        TestHttp.Response errors = TestHttp.get(base() + "/integrations/errors", adminToken);
        assertTrue(errors.body().contains("SKU_MAPPING_ERROR"), errors.body());
        // resolve requires notes
        TestHttp.Response errorsPage = TestHttp.get(base() + "/integrations/errors", adminToken);
        List<?> errContent = (List<?>) errorsPage.jsonMap().get("content");
        String errId = errContent.stream().map(x -> (Map<?, ?>) x).findFirst()
                .map(x -> x.get("id").toString()).orElseThrow();
        TestHttp.Response unresolved = TestHttp.post(base() + "/integrations/errors/" + errId + "/resolve",
                adminToken, Map.of("resolutionStatus", "RESOLVED"));
        assertEquals(422, unresolved.status(), "resolution without notes rejected");
    }

    @Test
    @Order(18)
    void rbacAndDisconnect() {
        // viewer: read OK, mutate 403
        assertEquals(200, TestHttp.get(base() + "/integrations/channels", viewerToken).status());
        assertEquals(403, TestHttp.post(base() + "/integrations/channels/" + websiteId
                + "/inventory/sync", viewerToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/integrations/jobs/" + websiteId + "/retry",
                viewerToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/integrations/channels", viewerToken, Map.of(
                "code", "NOPE", "name", "Nope", "channelType", "OTHER",
                "authMethod", "NONE")).status());
        // disconnect → NOT_CONNECTED
        TestHttp.Response disc = TestHttp.post(base() + "/integrations/channels/" + shopifyId
                + "/disconnect", adminToken, null);
        assertEquals("NOT_CONNECTED", disc.jsonMap().get("connectionStatus"), disc.body());
        // unauthenticated webhook → 401/403 by Spring (no signature anyway)
        TestHttp.Response anon = TestHttp.postRaw(base() + "/integrations/channels", Map.of(), "{}");
        assertTrue(anon.status() == 401 || anon.status() == 403);
    }
}
