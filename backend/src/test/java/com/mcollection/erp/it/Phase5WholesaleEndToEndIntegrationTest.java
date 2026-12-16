package com.mcollection.erp.it;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Phase 5 end-to-end suite against real PostgreSQL — covers the brief's 30
 * mandatory scenarios: B2B customers, price lists (customer/category/default
 * fallback, quantity tiers, effective dates), quotations and single conversion,
 * sales orders with MOQ + price-override RBAC, credit validation (limits,
 * unauthorized exceptions, concurrent exposure), reservations (no
 * over-reservation), fulfillment, invoicing from fulfilled quantities,
 * receipts + verification + multi-invoice allocation (no over-allocation),
 * outstanding/aging math, wholesale returns + credit notes (no duplicates),
 * salesperson reporting, statements and RBAC sweeps.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase5WholesaleEndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken, salesmanToken, wsManagerToken, collectorToken, financeToken;
    static String salesmanId;
    static String warehouseId, locShelf1, locShelf2;
    static String variantA, variantB;
    static String customerC1, customerC2, customerC3;
    static String listCode;
    static String quoteId;
    static String orderC1, orderMoq, orderOverReserve;
    static String invoiceC1a, invoiceC1b;
    static String receiptId;

    private String login(String email, String password) {
        TestHttp.Response res = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", email, "password", password, "rememberMe", false));
        assertEquals(200, res.status(), "login failed for " + email + " → " + res.body());
        return res.jsonMap().get("token").toString();
    }

    private static BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private BigDecimal sellable(String variantId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty - reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'SELLABLE' AND warehouse_id = ?::uuid
                """, BigDecimal.class, UUID.fromString(variantId), UUID.fromString(warehouseId));
        return v == null ? BigDecimal.ZERO : v;
    }

    private BigDecimal reservedOf(String variantId) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(reserved_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'SELLABLE' AND warehouse_id = ?::uuid
                """, BigDecimal.class, UUID.fromString(variantId), UUID.fromString(warehouseId));
        return v == null ? BigDecimal.ZERO : v;
    }

    private Map<String, Object> newCustomer(String token, String code, String name, String mobile,
                                            double creditLimit, int creditDays, String creditStatus) {
        return newCustomer(token, code, name, mobile, creditLimit, creditDays, creditStatus, null);
    }

    private Map<String, Object> newCustomer(String token, String code, String name, String mobile,
                                            double creditLimit, int creditDays, String creditStatus,
                                            String salespersonId) {
        List<?> cats = TestHttp.get(base() + "/customer-categories", adminToken).jsonList();
        String categoryId = cats.stream().map(c -> (Map<?, ?>) c)
                .filter(c -> "WHOLESALE".equals(c.get("code"))).findFirst()
                .map(c -> c.get("id").toString()).orElseThrow();
        java.util.HashMap<String, Object> body = new java.util.HashMap<>();
        body.put("code", code);
        body.put("businessName", name);
        body.put("contactPerson", "Owner " + code);
        body.put("mobile", mobile);
        body.put("email", code.toLowerCase() + "@example.in");
        body.put("billingAddress", "12 Market Street, Bengaluru");
        body.put("state", "KARNATAKA");
        body.put("city", "Bengaluru");
        body.put("pincode", "560001");
        body.put("categoryId", categoryId);
        body.put("creditLimit", creditLimit);
        body.put("creditPeriodDays", creditDays);
        body.put("creditStatus", creditStatus);
        body.put("paymentTerms", "Net " + creditDays);
        if (salespersonId != null) body.put("salespersonId", salespersonId);
        TestHttp.Response res = TestHttp.post(base() + "/customers", token, body);
        assertEquals(201, res.status(), res.body());
        return res.jsonMap();
    }

    private String createVariant(String prefix, String name, double price, String size, String color) {
        String categoryId = TestHttp.get(base() + "/categories", adminToken).jsonList().stream()
                .map(c -> (Map<?, ?>) c.get("category"))
                .filter(c -> "FOOTWEAR".equals(c.get("code"))).findFirst()
                .map(c -> c.get("id").toString()).orElseThrow();
        String code = prefix + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        TestHttp.Response product = TestHttp.post(base() + "/products", adminToken, Map.of(
                "type", "SHOES", "code", code, "articleNo", prefix + "-ART", "name", name,
                "categoryId", categoryId, "origin", "INDIA"));
        assertEquals(201, product.status(), product.body());
        String pid = product.jsonMap().get("id").toString();
        TestHttp.Response v = TestHttp.post(base() + "/products/" + pid + "/variants", adminToken, Map.of(
                "sizeSystem", "UK", "sizeValue", size, "colorName", color,
                "packaging", "WITHOUT_BOX", "sellingPrice", price));
        assertEquals(201, v.status(), v.body());
        String vid = v.jsonMap().get("id").toString();
        assertEquals(201, TestHttp.post(base() + "/variants/" + vid + "/generate-sku", adminToken, null).status());
        assertEquals(200, TestHttp.put(base() + "/products/" + pid + "/status", adminToken,
                Map.of("status", "ACTIVE")).status());
        return vid;
    }

    private String fulfillAndInvoice(String orderId, String token, String idemPrefix, BigDecimal qty) {
        String lineId = ((List<?>) TestHttp.get(base() + "/wholesale/orders/" + orderId, token)
                .jsonMap().get("items")).stream().map(i -> (Map<?, ?>) i)
                .findFirst().map(i -> i.get("id").toString()).orElseThrow();
        TestHttp.Response res = TestHttp.post(base() + "/wholesale/orders/" + orderId + "/fulfill", token,
                Map.of("notes", "test dispatch", "lines", List.of(
                        Map.of("orderItemId", lineId, "qty", qty))), idemPrefix + "-FF");
        assertEquals(201, res.status(), res.body());
        TestHttp.Response inv = TestHttp.post(base() + "/wholesale/orders/" + orderId + "/invoice", token,
                null, idemPrefix + "-INV");
        assertEquals(201, inv.status(), inv.body());
        return inv.jsonMap().get("id").toString();
    }

    // ------------------------------------------------------------- setup

    @Test
    @Order(1)
    void loginPrepareUsersAndWarehouse() {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        record UserSpec(String email, String password, String role, String name) {}
        List<UserSpec> specs = List.of(
                new UserSpec("sales5-" + suffix + "@mcollection.in", "Sales5!2026x", "SALESPERSON", "Sam Sales"),
                new UserSpec("wsmgr5-" + suffix + "@mcollection.in", "WsMgr5!2026x", "WHOLESALE_MANAGER", "Wanda Manager"),
                new UserSpec("coll5-" + suffix + "@mcollection.in", "Coll5!2026x", "COLLECTION_STAFF", "Carl Collector"),
                new UserSpec("fin5-" + suffix + "@mcollection.in", "Fin5!2026x", "FINANCE_MANAGER", "Fiona Finance"));
        for (UserSpec s : specs) {
            assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                    "email", s.email(), "password", s.password(), "fullName", s.name(),
                    "roles", List.of(s.role()))).status(), s.email());
        }
        salesmanToken = login(specs.get(0).email(), specs.get(0).password());
        TestHttp.Response usersRes = TestHttp.get(base() + "/users", adminToken);
        List<?> usersList = usersRes.jsonMap().containsKey("content")
                ? (List<?>) usersRes.jsonMap().get("content") : usersRes.jsonList();
        salesmanId = usersList.stream().map(u -> (Map<?, ?>) u)
                .filter(u -> specs.get(0).email().equals(u.get("email")))
                .findFirst().map(u -> u.get("id").toString()).orElseThrow();
        wsManagerToken = login(specs.get(1).email(), specs.get(1).password());
        collectorToken = login(specs.get(2).email(), specs.get(2).password());
        financeToken = login(specs.get(3).email(), specs.get(3).password());

        warehouseId = ((Map<?, ?>) TestHttp.get(base() + "/warehouses", adminToken).jsonList()
                .stream().map(w -> (Map<?, ?>) w).filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow()).get("id").toString();
        TestHttp.Response rack = TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "R06", "shelfCount", 2, "defaultShelfCapacity", 400));
        assertEquals(201, rack.status(), rack.body());
        List<?> shelves = rack.jsonList();
        locShelf1 = locationByCode(((Map<?, ?>) shelves.get(0)).get("code").toString());
        locShelf2 = locationByCode(((Map<?, ?>) shelves.get(1)).get("code").toString());
    }

    private String locationByCode(String code) {
        return TestHttp.get(base() + "/warehouses/" + warehouseId + "/locations", adminToken)
                .jsonList().stream().map(l -> (Map<?, ?>) l)
                .filter(l -> code.equals(l.get("code")))
                .findFirst().map(l -> l.get("id").toString()).orElseThrow();
    }

    @Test
    @Order(2)
    void productsAndStock() {
        variantA = createVariant("P5A", "Phase5 Bulk Tee A", 500.0, "UK 8", "BLACK");
        variantB = createVariant("P5B", "Phase5 Bulk Tee B", 400.0, "UK 9", "WHITE");
        assertEquals(201, TestHttp.post(base() + "/inventory/opening-stock", adminToken, Map.of(
                "warehouseId", warehouseId, "referenceNo", "P5-GO-LIVE",
                "reason", "Phase 5 wholesale test stock",
                "lines", List.of(
                        Map.of("variantId", variantA, "locationId", locShelf1, "quantity", 40),
                        Map.of("variantId", variantA, "locationId", locShelf2, "quantity", 20),
                        Map.of("variantId", variantB, "locationId", locShelf1, "quantity", 20)))).status());
        assertEquals(0, new BigDecimal("60").compareTo(sellable(variantA)));
    }

    // ------------------------------------ scenarios 1, 2: customers

    @Test
    @Order(3)
    void wholesaleCustomerCreated_duplicateCodeRejected() {
        Map<String, Object> c1 = newCustomer(salesmanToken, "CUST-P5-1", "Bengaluru Bulk Traders",
                "9900112233", 100000, 30, "ACTIVE", salesmanId);
        customerC1 = c1.get("id").toString();
        assertEquals(salesmanId, c1.get("salespersonId"));
        assertEquals("ACTIVE", c1.get("status"));
        assertTrue(bd(c1.get("creditLimit")).compareTo(new BigDecimal("100000")) == 0);

        TestHttp.Response dup = TestHttp.post(base() + "/customers", salesmanToken, Map.of(
                "code", "cust-p5-1", "businessName", "Duplicate Traders", "mobile", "9900112244",
                "categoryId", TestHttp.get(base() + "/customer-categories", adminToken).jsonList()
                        .stream().map(x -> (Map<?, ?>) x).filter(x -> "WHOLESALE".equals(x.get("code")))
                        .findFirst().map(x -> x.get("id").toString()).orElseThrow()));
        assertEquals(409, dup.status(), "duplicate customer code must be rejected: " + dup.body());

        Map<String, Object> c2 = newCustomer(adminToken, "CUST-P5-2", "Hubli Retail Mart",
                "9900112255", 10000, 15, "ACTIVE");
        customerC2 = c2.get("id").toString();
        Map<String, Object> c3 = newCustomer(adminToken, "CUST-P5-3", "Mysuru Distributors",
                "9900112666", 10000, 15, "ACTIVE");
        customerC3 = c3.get("id").toString();
    }

    // ------------------- scenarios 3, 4, 5, 6: price lists + resolution

    @Test
    @Order(4)
    void priceLists_assignments_resolution() {
        // scenario 6: a not-yet-effective list must be ignored
        TestHttp.Response future = TestHttp.post(base() + "/wholesale/price-lists", adminToken, Map.of(
                "code", "PL-FUTURE", "name", "Future Distributor", "listType", "DISTRIBUTOR",
                "effectiveFrom", "2099-01-01", "items", List.of(Map.of(
                        "variantId", variantA, "minQty", 1, "fixedPrice", 99))));
        assertEquals(201, future.status(), future.body());

        TestHttp.Response pl = TestHttp.post(base() + "/wholesale/price-lists", wsManagerToken, Map.of(
                "code", "PL-WS-P5", "name", "Wholesale Standard", "listType", "WHOLESALE",
                "priority", 10, "effectiveFrom", "2026-01-01",
                "items", List.of(
                        Map.of("variantId", variantA, "minQty", 1, "discountPercent", 10),
                        Map.of("variantId", variantA, "minQty", 10, "fixedPrice", 380),
                        Map.of("variantId", variantB, "minQty", 5, "fixedPrice", 340))));
        assertEquals(201, pl.status(), pl.body());
        String plId = pl.jsonMap().get("id").toString();
        listCode = "PL-WS-P5";

        // scenario 3: assign to C1 (customer scope)
        TestHttp.Response assign = TestHttp.post(base() + "/wholesale/price-lists/" + plId + "/assignments",
                wsManagerToken, Map.of("priceListId", plId, "scope", "CUSTOMER", "customerId", customerC1));
        assertEquals(201, assign.status(), assign.body());

        // scenario 4: customer-specific pricing (tier 1: 10% off 500)
        TestHttp.Response r1 = TestHttp.get(base() + "/wholesale/price-resolve?variantId=" + variantA
                + "&qty=5&customerId=" + customerC1, adminToken);
        assertEquals(200, r1.status(), r1.body());
        assertEquals(0, new BigDecimal("450.0000").compareTo(bd(r1.jsonMap().get("unitPrice"))));
        assertEquals(listCode, r1.jsonMap().get("source"));

        // scenario 5: quantity-based pricing (tier min 10: fixed 380)
        TestHttp.Response r10 = TestHttp.get(base() + "/wholesale/price-resolve?variantId=" + variantA
                + "&qty=12&customerId=" + customerC1, adminToken);
        assertEquals(0, new BigDecimal("380.0000").compareTo(bd(r10.jsonMap().get("unitPrice"))));

        // scenario 6: future-effective list never wins
        TestHttp.Response rFuture = TestHttp.get(base() + "/wholesale/price-resolve?variantId=" + variantA
                + "&qty=2&customerId=" + customerC2, adminToken);
        assertEquals("MASTER", rFuture.jsonMap().get("source"),
                "C2 has no assignment; future list must be ignored → master fallback");
        assertEquals(0, new BigDecimal("500.0000").compareTo(bd(rFuture.jsonMap().get("unitPrice"))));
    }

    // --------------------------------- scenarios 7, 8: quotation lifecycle

    @Test
    @Order(5)
    void quotationCreated_convertedExactlyOnce() {
        TestHttp.Response q = TestHttp.post(base() + "/wholesale/quotations", salesmanToken, Map.of(
                "customerId", customerC1, "validUntil", "2099-12-31",
                "deliveryNotes", "Deliver in 2 lots", "paymentTerms", "Net 30",
                "items", List.of(Map.of("variantId", variantA, "qty", 20))));
        assertEquals(201, q.status(), q.body());
        quoteId = q.jsonMap().get("id").toString();
        assertEquals("DRAFT", q.jsonMap().get("status"));
        // pricing snapshot from the assigned list: 20 ≥ 10 → 380/unit → 7600
        assertEquals(0, new BigDecimal("7600").compareTo(bd(q.jsonMap().get("grandTotal"))), q.body());

        assertEquals(200, TestHttp.post(base() + "/wholesale/quotations/" + quoteId + "/send",
                salesmanToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/wholesale/quotations/" + quoteId + "/accept",
                salesmanToken, null).status(), "accept requires QUOTATION_APPROVE");
        assertEquals(200, TestHttp.post(base() + "/wholesale/quotations/" + quoteId + "/accept",
                wsManagerToken, null).status());

        TestHttp.Response conv = TestHttp.post(base() + "/wholesale/quotations/" + quoteId
                + "/convert?warehouseId=" + warehouseId, salesmanToken, null, "QUOTE-CONV-1");
        assertEquals(200, conv.status(), conv.body());
        String orderId = conv.jsonMap().get("orderId").toString();
        TestHttp.Response order = TestHttp.get(base() + "/wholesale/orders/" + orderId, adminToken);
        assertEquals("PENDING_APPROVAL", order.jsonMap().get("status"));
        assertEquals(quoteId, order.jsonMap().get("quotationId"));

        // scenario 8: duplicate conversion → 409
        TestHttp.Response dup = TestHttp.post(base() + "/wholesale/quotations/" + quoteId
                + "/convert?warehouseId=" + warehouseId, salesmanToken, null, "QUOTE-CONV-2");
        assertEquals(409, dup.status(), "second conversion must be rejected: " + dup.body());
        orderC1 = orderId;
    }

    // ------------------------ scenarios 9, 10, 11: orders, MOQ, overrides

    @Test
    @Order(6)
    void salesOrder_moq_priceOverrideRules() {
        // scenario 10: unauthorized price override (salesperson has no PRICE_OVERRIDE)
        TestHttp.Response override = TestHttp.post(base() + "/wholesale/orders", salesmanToken, Map.of(
                "customerId", customerC1, "warehouseId", warehouseId,
                "items", List.of(Map.of("variantId", variantB, "qty", 10, "unitPrice", 250))));
        assertEquals(422, override.status(), "override without permission must fail: " + override.body());

        // manager HAS PRICE_OVERRIDE — allowed
        TestHttp.Response ok = TestHttp.post(base() + "/wholesale/orders", wsManagerToken, Map.of(
                "customerId", customerC1, "warehouseId", warehouseId,
                "items", List.of(Map.of("variantId", variantB, "qty", 10, "unitPrice", 250))));
        assertEquals(201, ok.status(), ok.body());
        Map<?, ?> item = ((List<?>) ok.jsonMap().get("items")).get(0) instanceof Map<?, ?> m ? m : null;
        assertNotNull(item);
        assertEquals(Boolean.TRUE, item.get("priceOverridden"));
        assertEquals("MANUAL_OVERRIDE", item.get("priceSource"));

        // scenario 11: minimum order quantity
        TestHttp.Response moq = TestHttp.post(base() + "/wholesale/orders", salesmanToken, Map.of(
                "customerId", customerC1, "warehouseId", warehouseId,
                "items", List.of(Map.of("variantId", variantB, "qty", 3, "minQty", 5))));
        assertEquals(422, moq.status(), "qty below min must be rejected: " + moq.body());

        // scenario 9: normal wholesale order (no override, tier pricing)
        TestHttp.Response normal = TestHttp.post(base() + "/wholesale/orders?submit=true",
                salesmanToken, Map.of(
                        "customerId", customerC1, "warehouseId", warehouseId,
                        "items", List.of(Map.of("variantId", variantB, "qty", 12))));
        assertEquals(201, normal.status(), normal.body());
        orderMoq = normal.jsonMap().get("id").toString();
        assertEquals(0, new BigDecimal("4080").compareTo(bd(normal.jsonMap().get("grandTotal"))),
                "12 × 340 (tier min 5) = 4080");
        // confirm so the reservation/fulfillment flow can run (credit-checked)
        TestHttp.Response confirmed = TestHttp.post(base() + "/wholesale/orders/" + orderMoq + "/confirm",
                wsManagerToken, Map.of(), "CONFIRM-MOQ");
        assertEquals(200, confirmed.status(), confirmed.body());
        assertEquals("CONFIRMED", confirmed.jsonMap().get("status"));
    }

    // --------------------- scenarios 16, 17, 18: credit limits + exceptions

    @Test
    @Order(7)
    void creditLimitEnforced_exceptionsAuthorized() {
        // scenario 16: order above the approved limit → confirm fails with numbers in the message
        TestHttp.Response big = TestHttp.post(base() + "/wholesale/orders?submit=true", salesmanToken, Map.of(
                "customerId", customerC2, "warehouseId", warehouseId,
                "items", List.of(Map.of("variantId", variantA, "qty", 30)))); // 30 × 500 = 15000 > 10000
        assertEquals(201, big.status(), big.body());
        String bigOrderId = big.jsonMap().get("id").toString();
        TestHttp.Response confirm = TestHttp.post(base() + "/wholesale/orders/" + bigOrderId + "/confirm",
                wsManagerToken, Map.of(), "CREDIT-C2-1");
        assertEquals(422, confirm.status(), "credit limit must be enforced: " + confirm.body());
        assertTrue(confirm.body().contains("Credit validation failed"), confirm.body());

        // scenario 17: unauthorized exception — manager lacks CREDIT_OVERRIDE_APPROVE
        TestHttp.Response unauthorized = TestHttp.post(base() + "/wholesale/orders/" + bigOrderId + "/confirm",
                wsManagerToken, Map.of("overrideApproved", true, "overrideReason", "good customer"),
                "CREDIT-C2-1B");
        assertEquals(403, unauthorized.status(), "override requires CREDIT_OVERRIDE_APPROVE: " + unauthorized.body());

        // finance CAN approve the exception
        TestHttp.Response approved = TestHttp.post(base() + "/wholesale/orders/" + bigOrderId + "/confirm",
                financeToken, Map.of("overrideApproved", true, "overrideReason",
                        "Long-standing customer, guaranteed payment this week"), "CREDIT-C2-1C");
        assertEquals(200, approved.status(), approved.body());
        assertEquals(Boolean.TRUE, approved.jsonMap().get("creditException"));
        Map<?, ?> credit = TestHttp.get(base() + "/customers/" + customerC2 + "/credit", financeToken).jsonMap();
        assertTrue(((List<?>) credit.get("approvals")).size() >= 1, "exception must be recorded");
    }

    @Test
    @Order(8)
    void concurrentOrders_cannotExceedCreditExposure() throws Exception {
        // C3: limit 10000; two 6000 orders raced → exactly one confirms
        String o1 = ((Map<?, ?>) TestHttp.post(base() + "/wholesale/orders?submit=true", salesmanToken,
                Map.of("customerId", customerC3, "warehouseId", warehouseId,
                        "items", List.of(Map.of("variantId", variantA, "qty", 12)))).jsonMap())
                .get("id").toString(); // 12 × 500 = 6000
        String o2 = ((Map<?, ?>) TestHttp.post(base() + "/wholesale/orders?submit=true", salesmanToken,
                Map.of("customerId", customerC3, "warehouseId", warehouseId,
                        "items", List.of(Map.of("variantId", variantA, "qty", 12)))).jsonMap())
                .get("id").toString();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            results.add(pool.submit((Callable<Integer>) () -> TestHttp.post(
                    base() + "/wholesale/orders/" + o1 + "/confirm", adminToken, Map.of(), "RACE-C3-A").status()));
            results.add(pool.submit((Callable<Integer>) () -> TestHttp.post(
                    base() + "/wholesale/orders/" + o2 + "/confirm", adminToken, Map.of(), "RACE-C3-B").status()));
            int okCount = 0;
            for (Future<Integer> f : results) okCount += f.get(60, TimeUnit.SECONDS) == 200 ? 1 : 0;
            assertEquals(1, okCount, "exactly one of the two racing orders may confirm: exposures 12000 > 10000");
        } finally {
            pool.shutdownNow();
        }
        Map<?, ?> credit = TestHttp.get(base() + "/customers/" + customerC3 + "/credit", adminToken).jsonMap();
        assertEquals(0, new BigDecimal("6000").compareTo(bd(credit.get("committedOrderExposure"))),
                credit.toString());
    }

    // --------------------------- scenarios 12, 13: reservations

    @Test
    @Order(9)
    void reservations_reserveAndPreventOverReservation() {
        BigDecimal reservedBefore = reservedOf(variantB);
        TestHttp.Response res = TestHttp.post(base() + "/wholesale/orders/" + orderMoq + "/reserve",
                wsManagerToken, null, "RESERVE-MOQ");
        assertEquals(200, res.status(), res.body());
        assertEquals("RESERVED", res.jsonMap().get("status"));
        // reservation is NOT a deduction: on-hand unchanged, reserved_qty up, availability down
        assertEquals(0, reservedBefore.add(new BigDecimal("12")).compareTo(reservedOf(variantB)));
        assertEquals(0, new BigDecimal("20").compareTo(
                jdbc.queryForObject("SELECT on_hand_qty FROM stock_balances WHERE variant_id = ?::uuid "
                        + "AND location_id = ?::uuid AND stock_status = 'SELLABLE'",
                        BigDecimal.class, UUID.fromString(variantB), UUID.fromString(locShelf1))),
                "reservation must not change on-hand");

        // scenario 13: over-reservation impossible
        TestHttp.Response big = TestHttp.post(base() + "/wholesale/orders?submit=true", salesmanToken, Map.of(
                "customerId", customerC1, "warehouseId", warehouseId,
                "items", List.of(Map.of("variantId", variantA, "qty", 9999))));
        assertEquals(201, big.status(), big.body());
        orderOverReserve = big.jsonMap().get("id").toString();
        TestHttp.Response confirmBig = TestHttp.post(base() + "/wholesale/orders/" + orderOverReserve
                + "/confirm", financeToken, Map.of("overrideApproved", true,
                    "overrideReason", "Over-reservation scenario test order"), "RESERVE-BIG-1");
        assertEquals(200, confirmBig.status(), confirmBig.body());
        TestHttp.Response overReserve = TestHttp.post(base() + "/wholesale/orders/" + orderOverReserve
                + "/reserve", wsManagerToken, null, "RESERVE-BIG-2");
        assertEquals(422, overReserve.status(), "cannot reserve more than available: " + overReserve.body());

        // cancel releases reservations (policy) and the big order is cancelled
        TestHttp.Response cancel = TestHttp.post(base() + "/wholesale/orders/" + orderOverReserve + "/cancel",
                wsManagerToken, Map.of("reason", "Cannot fulfill — test order"));
        assertEquals(200, cancel.status(), cancel.body());
        assertEquals("CANCELLED", cancel.jsonMap().get("status"));
    }

    // --------------------- scenarios 14, 15: fulfillment + invoicing

    @Test
    @Order(10)
    void fulfillmentAndInvoicing_fromEligibleQuantities() {
        BigDecimal onHandBefore = jdbc.queryForObject(
                "SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances WHERE variant_id = ?::uuid "
                + "AND warehouse_id = ?::uuid", BigDecimal.class,
                UUID.fromString(variantB), UUID.fromString(warehouseId));
        // scenario 14: fulfill the reserved order — ISSUE movements, consumed reservations
        TestHttp.Response ff = TestHttp.post(base() + "/wholesale/orders/" + orderMoq + "/fulfill",
                wsManagerToken, Map.of("notes", "Truck 1", "lines", List.of(
                        Map.of("orderItemId", firstLineId(orderMoq), "qty", 12))), "FF-MOQ-1");
        assertEquals(201, ff.status(), ff.body());
        assertEquals("FULFILLED", TestHttp.get(base() + "/wholesale/orders/" + orderMoq, adminToken)
                .jsonMap().get("status"));
        BigDecimal onHandAfter = jdbc.queryForObject(
                "SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances WHERE variant_id = ?::uuid "
                + "AND warehouse_id = ?::uuid", BigDecimal.class,
                UUID.fromString(variantB), UUID.fromString(warehouseId));
        assertEquals(0, onHandBefore.subtract(new BigDecimal("12")).compareTo(onHandAfter),
                "fulfillment deducts exactly once (on-hand)");
        assertEquals(0, BigDecimal.ZERO.compareTo(reservedOf(variantB)),
                "reservations consumed at fulfillment");
        assertEquals(0, BigDecimal.ZERO.compareTo(reservedOf(variantB)),
                "consumed reservations release reserved_qty");

        // scenario 15: invoice eligible quantities; duplicate invoicing prevented
        TestHttp.Response inv = TestHttp.post(base() + "/wholesale/orders/" + orderMoq + "/invoice",
                financeToken, null, "INV-MOQ-1");
        assertEquals(201, inv.status(), inv.body());
        assertEquals(0, new BigDecimal("4080").compareTo(bd(inv.jsonMap().get("grandTotal"))));
        assertEquals("INVOICED", TestHttp.get(base() + "/wholesale/orders/" + orderMoq, adminToken)
                .jsonMap().get("status"));
        TestHttp.Response dup = TestHttp.post(base() + "/wholesale/orders/" + orderMoq + "/invoice",
                financeToken, null, "INV-MOQ-2");
        assertEquals(422, dup.status(), "nothing eligible → duplicate invoicing prevented: " + dup.body());
        invoiceC1a = inv.jsonMap().get("id").toString();
        Map<?, ?> invView = TestHttp.get(base() + "/wholesale/orders/invoices/" + invoiceC1a, adminToken).jsonMap();
        assertNotNull(invView.get("dueDate"), "due date = invoice date + credit period");
        assertTrue(((String) invView.get("dueDate")).compareTo("2099") < 0);
    }

    private String firstLineId(String orderId) {
        return ((List<?>) TestHttp.get(base() + "/wholesale/orders/" + orderId, adminToken)
                .jsonMap().get("items")).stream().map(i -> (Map<?, ?>) i)
                .findFirst().map(i -> i.get("id").toString()).orElseThrow();
    }

    // ------------- scenarios 19, 20, 21, 22: receipts + allocation

    @Test
    @Order(11)
    void collections_verify_allocate_multiInvoice() {
        // second invoice for C1 (confirm the quote order, then fulfill + invoice)
        TestHttp.Response conf = TestHttp.post(base() + "/wholesale/orders/" + orderC1 + "/confirm",
                wsManagerToken, Map.of(), "CONFIRM-QUOTE-ORDER");
        assertEquals(200, conf.status(), conf.body());
        TestHttp.Response res = TestHttp.post(base() + "/wholesale/orders/" + orderC1 + "/reserve",
                wsManagerToken, null, "RESERVE-QUOTE-ORDER");
        assertEquals(200, res.status(), res.body());
        invoiceC1b = fulfillAndInvoice(orderC1, wsManagerToken, "QUOTE-ORDER", new BigDecimal("20"));

        // scenario 19: partial payment recorded — PENDING, never counted as collected
        TestHttp.Response rec = TestHttp.post(base() + "/receivables/collections", collectorToken,
                Map.of("customerId", customerC1, "amount", 6000, "method", "BANK_TRANSFER",
                        "txnId", "NEFT-88121", "notes", "Part payment Dec"), "RECEIPT-1");
        assertEquals(201, rec.status(), rec.body());
        receiptId = rec.jsonMap().get("id").toString();
        assertEquals("PENDING", rec.jsonMap().get("status"));

        // pending money is not outstanding reduction
        Map<?, ?> outBefore = TestHttp.get(base() + "/receivables/customers/" + customerC1 + "/outstanding",
                adminToken).jsonMap();
        assertEquals(0, new BigDecimal("11680").compareTo(bd(outBefore.get("totalOutstanding"))),
                "pending receipt must not reduce outstanding: " + outBefore.toString());

        // scenario 20: verification is PAYMENT_VERIFY-only (collector lacks it)
        assertEquals(403, TestHttp.post(base() + "/receivables/collections/" + receiptId + "/verify",
                collectorToken, Map.of("approve", true)).status());
        assertEquals(200, TestHttp.post(base() + "/receivables/collections/" + receiptId + "/verify",
                financeToken, Map.of("approve", true)).status());

        // scenario 21: allocate across TWO invoices
        TestHttp.Response alloc = TestHttp.post(base() + "/receivables/collections/" + receiptId + "/allocate",
                collectorToken, Map.of("lines", List.of(
                        Map.of("invoiceId", invoiceC1a, "amount", 4080),
                        Map.of("invoiceId", invoiceC1b, "amount", 1920))), "ALLOC-1");
        assertEquals(200, alloc.status(), alloc.body());
        assertEquals("FULLY_ALLOCATED", alloc.jsonMap().get("status"));
        Map<?, ?> inv1 = TestHttp.get(base() + "/wholesale/orders/invoices/" + invoiceC1a, adminToken).jsonMap();
        assertEquals(0, BigDecimal.ZERO.compareTo(bd(inv1.get("outstanding"))), "INV1 fully settled");
        assertEquals("PAID", inv1.get("paymentStatus"));
        Map<?, ?> inv2 = TestHttp.get(base() + "/wholesale/orders/invoices/" + invoiceC1b, adminToken).jsonMap();
        assertEquals(0, new BigDecimal("5680").compareTo(bd(inv2.get("outstanding"))),
                "7600 − 1920 = 5680");

        // scenario 22: over-allocation prevented (receipt fully allocated)
        TestHttp.Response over = TestHttp.post(base() + "/receivables/collections/" + receiptId + "/allocate",
                collectorToken, Map.of("lines", List.of(
                        Map.of("invoiceId", invoiceC1b, "amount", 100))), "ALLOC-2");
        assertEquals(422, over.status(), "no unallocated money left: " + over.body());
        // over invoice outstanding also prevented
        TestHttp.Response rec2 = TestHttp.post(base() + "/receivables/collections", financeToken,
                Map.of("customerId", customerC1, "amount", 99999, "method", "CASH"), "RECEIPT-2");
        assertEquals(201, rec2.status(), rec2.body());
        String rec2Id = rec2.jsonMap().get("id").toString();
        TestHttp.post(base() + "/receivables/collections/" + rec2Id + "/verify", financeToken,
                Map.of("approve", true));
        TestHttp.Response overInv = TestHttp.post(base() + "/receivables/collections/" + rec2Id + "/allocate",
                financeToken, Map.of("lines", List.of(
                        Map.of("invoiceId", invoiceC1b, "amount", 99999))), "ALLOC-3");
        assertEquals(422, overInv.status(), "allocation above invoice outstanding must fail: " + overInv.body());
    }

    // ------------------- scenarios 23, 24: outstanding + aging

    @Test
    @Order(12)
    void outstandingAndAging_matchPostedData() {
        Map<?, ?> out = TestHttp.get(base() + "/receivables/customers/" + customerC1 + "/outstanding",
                adminToken).jsonMap();
        BigDecimal sqlOutstanding = jdbc.queryForObject("""
                SELECT COALESCE(SUM(grand_total - paid_total - credit_note_total), 0)
                FROM wholesale_invoices WHERE customer_id = ?::uuid AND status = 'COMPLETED'
                """, BigDecimal.class, UUID.fromString(customerC1));
        assertEquals(0, sqlOutstanding.compareTo(bd(out.get("totalOutstanding"))),
                "outstanding must match posted data");
        assertEquals(0, new BigDecimal("5680").compareTo(bd(out.get("currentDue"))), out.toString());

        // scenario 24: aging by DUE date — simulate a 45-day-old invoice
        jdbc.update("UPDATE wholesale_invoices SET due_date = CURRENT_DATE - 45 WHERE id = ?::uuid",
                UUID.fromString(invoiceC1b));
        Map<?, ?> out2 = TestHttp.get(base() + "/receivables/customers/" + customerC1 + "/outstanding",
                adminToken).jsonMap();
        assertEquals(0, bd(out2.get("currentDue")).compareTo(BigDecimal.ZERO),
                "overdue money leaves the current bucket");
        assertEquals(0, new BigDecimal("5680").compareTo(bd(out2.get("overdueAmount"))));
        Map<?, ?> row = ((List<?>) out2.get("invoices")).stream().map(r -> (Map<?, ?>) r)
                .filter(r -> invoiceC1b.equals(r.get("invoiceId"))).findFirst().orElseThrow();
        assertEquals("31_60", row.get("bucket"));
    }

    // --------- scenarios 25, 26, 27: wholesale returns + credit notes

    @Test
    @Order(13)
    void wholesaleReturns_creditNotes_noDuplicates() {
        // eligibility from invoice 2 (20 units of A at 380)
        TestHttp.Response elig = TestHttp.get(base() + "/wholesale/returns/eligibility?invoiceId="
                + invoiceC1b, salesmanToken);
        assertEquals(200, elig.status(), elig.body());
        Map<?, ?> row = elig.jsonList().stream().map(r -> (Map<?, ?>) r).findFirst().orElseThrow();
        String invoiceItemId = row.get("invoiceItemId").toString();
        assertEquals(0, new BigDecimal("20").compareTo(bd(row.get("eligibleQty"))));

        // scenario 27: over-return rejected
        TestHttp.Response over = TestHttp.post(base() + "/wholesale/returns?invoiceId=" + invoiceC1b,
                salesmanToken, Map.of("reason", "Quality complaint",
                        "lines", List.of(Map.of("invoiceItemId", invoiceItemId, "qty", 25,
                                "condition", "RESALABLE"))));
        assertEquals(422, over.status(), "over-return must be rejected: " + over.body());

        // 3 resalable + 2 damaged
        TestHttp.Response ret = TestHttp.post(base() + "/wholesale/returns?invoiceId=" + invoiceC1b,
                salesmanToken, Map.of("reason", "Bulk quality complaint",
                        "lines", List.of(
                                Map.of("invoiceItemId", invoiceItemId, "qty", 3, "condition", "RESALABLE"),
                                Map.of("invoiceItemId", invoiceItemId, "qty", 2, "condition", "DAMAGED"))));
        assertEquals(201, ret.status(), ret.body());
        String returnId = ret.jsonMap().get("id").toString();
        assertEquals(0, new BigDecimal("1900").compareTo(bd(ret.jsonMap().get("refundAmount"))),
                "5 × 380 = 1900");

        // RBAC: salesman cannot approve; approve records refund method
        assertEquals(403, TestHttp.post(base() + "/wholesale/returns/" + returnId + "/approve",
                salesmanToken, null).status());
        TestHttp.Response approved = TestHttp.post(base() + "/wholesale/returns/" + returnId + "/approve",
                wsManagerToken, Map.of("refundMethod", "CREDIT_NOTE", "refundReference", "Cust ledger"));
        assertEquals(200, approved.status(), approved.body());

        BigDecimal sellableBefore = sellable(variantA);
        BigDecimal damagedBefore = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'DAMAGED'
                """, BigDecimal.class, UUID.fromString(variantA));
        // scenario 25: post (CREDIT_NOTE_CREATE only) — salesperson cannot post;
        // the manager CAN (manager seed carries CREDIT_NOTE_CREATE)
        assertEquals(403, TestHttp.post(base() + "/wholesale/returns/" + returnId + "/post",
                salesmanToken, null, "WRET-0").status(),
                "posting a wholesale return requires CREDIT_NOTE_CREATE");
        TestHttp.Response posted = TestHttp.post(base() + "/wholesale/returns/" + returnId + "/post",
                adminToken, null, "WRET-1");
        assertEquals(200, posted.status(), posted.body());
        assertEquals(0, sellableBefore.add(new BigDecimal("3")).compareTo(sellable(variantA)),
                "resalable returns to SELLABLE");
        BigDecimal damagedAfter = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'DAMAGED'
                """, BigDecimal.class, UUID.fromString(variantA));
        assertEquals(0, damagedBefore.add(new BigDecimal("2")).compareTo(damagedAfter),
                "damaged return does not enter available stock");

        // scenario 26: credit note issued + applied
        assertEquals("MC-CNT-", ((String) posted.jsonMap().get("creditNo")).substring(0, 7));
        assertEquals(0, new BigDecimal("1900").compareTo(bd(posted.jsonMap().get("refundAmount"))));
        Map<?, ?> inv = TestHttp.get(base() + "/wholesale/orders/invoices/" + invoiceC1b, adminToken).jsonMap();
        assertEquals(0, new BigDecimal("3780").compareTo(bd(inv.get("outstanding"))),
                "5680 − 1900 credit note = 3780");
        List<?> creditNotes = TestHttp.get(base() + "/wholesale/credit-notes", adminToken).jsonList();
        assertEquals(1, creditNotes.stream().filter(cn ->
                returnId.equals(((Map<?, ?>) cn).get("returnId"))).count(),
                "exactly one credit note per return");
    }

    // --------------- scenarios 28, 29, 30: reports, statement, RBAC sweep

    @Test
    @Order(14)
    void salespersonReport_customerStatement_rbac() {
        // scenario 28: salesperson report from real orders
        TestHttp.Response sp = TestHttp.get(base() + "/reports/wholesale/salespersons?from=2026-01-01",
                adminToken);
        assertEquals(200, sp.status(), sp.body());
        assertTrue(sp.jsonList().size() >= 1, "salesperson rows must exist for real orders");
        boolean hasSalesValue = sp.jsonList().stream().map(r -> (Map<?, ?>) r)
                .anyMatch(r -> bd(r.get("order_value")).signum() > 0);
        assertTrue(hasSalesValue, "order values must come from real orders");

        // scenario 29: customer statement = invoices − receipts − credit notes
        TestHttp.Response st = TestHttp.get(base() + "/receivables/customers/" + customerC1 + "/statement", adminToken);
        assertEquals(200, st.status(), st.body());
        assertEquals("Opening balance not migrated — statement runs from ERP go-live records",
                st.jsonMap().get("openingBalanceNote"));
        List<?> rows = (List<?>) st.jsonMap().get("rows");
        BigDecimal closing = bd(st.jsonMap().get("closingBalance"));
        // the statement is a document ledger: closing = Σ COMPLETED invoices
        // − Σ verified receipts (incl. the unallocated advance receipt from the
        // over-allocation scenario) − Σ applied credit notes
        BigDecimal expected = jdbc.queryForObject("""
                SELECT (SELECT COALESCE(SUM(grand_total), 0) FROM wholesale_invoices
                          WHERE customer_id = ?::uuid AND status = 'COMPLETED')
                     - (SELECT COALESCE(SUM(amount), 0) FROM customer_receipts
                          WHERE customer_id = ?::uuid
                            AND status IN ('VERIFIED','PARTIALLY_ALLOCATED','FULLY_ALLOCATED'))
                     - (SELECT COALESCE(SUM(amount), 0) FROM wholesale_credit_notes
                          WHERE customer_id = ?::uuid AND status = 'APPLIED')
                """, BigDecimal.class, UUID.fromString(customerC1),
                UUID.fromString(customerC1), UUID.fromString(customerC1));
        assertEquals(0, expected.compareTo(closing), "statement closing balance = posted documents");
        assertTrue(rows.size() >= 3, "statement must show invoices, receipts and credit note rows");

        // scenario 30: RBAC sweep on sensitive endpoints
        assertEquals(403, TestHttp.post(base() + "/wholesale/price-lists", salesmanToken, Map.of(
                "code", "NOPE", "name", "Nope", "listType", "SPECIAL", "effectiveFrom", "2026-01-01")).status(),
                "salesperson cannot create price lists");
        assertEquals(403, TestHttp.put(base() + "/customers/" + customerC1 + "/credit", salesmanToken,
                Map.of("creditLimit", 999999)).status(), "salesperson cannot edit credit limits");
        assertEquals(403, TestHttp.post(base() + "/wholesale/orders/" + orderC1 + "/confirm",
                salesmanToken, Map.of()).status(), "salesperson cannot confirm orders");
        assertEquals(403, TestHttp.post(base() + "/receivables/collections/" + receiptId + "/reverse",
                collectorToken, Map.of("reason", "no")).status(), "collector cannot reverse receipts");
        assertEquals(403, TestHttp.get(base() + "/reports/receivables/aging", collectorToken).status(),
                "aging report needs WHOLESALE_REPORT_VIEW");
        assertEquals(200, TestHttp.get(base() + "/reports/receivables/aging", financeToken).status());
        assertEquals(403, TestHttp.post(base() + "/wholesale/orders/" + orderC1 + "/fulfill",
                collectorToken, Map.of("notes", "x", "lines", List.of())).status(),
                "collector cannot fulfill orders");
    }
}
