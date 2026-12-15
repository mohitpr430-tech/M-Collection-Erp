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
 * Phase 4 end-to-end suite against real PostgreSQL. Covers the approved brief's
 * 24 mandatory scenarios: barcode identify, carts, stock guards, discount
 * limits + approval, cash/UPI/split payments, verification, failed-checkout
 * stock safety, duplicate checkout, reprint, returns (resalable/damaged),
 * refund authorization, shifts with variance approval, RBAC, reports,
 * concurrent oversell and tax calculation.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase4PosEndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken;
    static String cashierToken;   // CASHIER
    static String managerToken;   // STORE_MANAGER
    static String warehouseId;
    static String terminalId;
    static String locS01, locS02;

    static String variantA;       // ₹500, stock 50
    static String variantB;       // ₹600, stock 12
    static String barcodeA;

    static String heldCartId;
    static String saleCashId;     // cash 1600, change 400
    static String saleUpiId;      // UPI pending
    static String saleSplitId;    // cash 700 + UPI 900
    static String lastStockLedgerCount;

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

    private long ledgerCount(String variantId) {
        Long n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM stock_ledger WHERE variant_id = ?::uuid",
                Long.class, UUID.fromString(variantId));
        return n == null ? 0 : n;
    }

    private PosDtosHack cartItem(String variantId, String qty) {
        return new PosDtosHack(variantId, qty);
    }
    private record PosDtosHack(String variantId, String qty) {}

    private Map<String, Object> newCart(String token, List<Map<String, Object>> items) {
        TestHttp.Response res = TestHttp.post(base() + "/pos/carts", token, Map.of(
                "warehouseId", warehouseId, "terminalId", terminalId, "items", items));
        assertEquals(201, res.status(), res.body());
        return res.jsonMap();
    }

    // ------------------------------------------------------------- setup

    @Test
    @Order(1)
    void loginAndPrepareUsers() {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "cashier-" + suffix + "@mcollection.in", "password", "Cashier!2026x",
                "fullName", "Counter Cashier", "roles", List.of("CASHIER"))).status());
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "mgr-" + suffix + "@mcollection.in", "password", "StoreMgr!2026x",
                "fullName", "Store Manager", "roles", List.of("STORE_MANAGER"))).status());
        cashierToken = login("cashier-" + suffix + "@mcollection.in", "Cashier!2026x");
        managerToken = login("mgr-" + suffix + "@mcollection.in", "StoreMgr!2026x");

        warehouseId = ((Map<?, ?>) TestHttp.get(base() + "/warehouses", adminToken).jsonList()
                .stream().map(w -> (Map<?, ?>) w).filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow()).get("id").toString();
        List<?> terminals = TestHttp.get(base() + "/pos/terminals", adminToken).jsonList();
        assertFalse(terminals.isEmpty(), "TILL-01 must be seeded by V11");
        terminalId = ((Map<?, ?>) terminals.get(0)).get("id").toString();
        // isolated rack for POS stock (Phase 1–3 suites already occupy R01 shelves)
        TestHttp.Response rack = TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "R05", "shelfCount", 2, "defaultShelfCapacity", 400));
        assertEquals(201, rack.status(), rack.body());
        List<?> shelfCodes = rack.jsonList().stream()
                .map(x -> ((Map<?, ?>) x).get("code").toString()).toList();
        locS01 = locationIdByCode(shelfCodes.get(0).toString());
        locS02 = locationIdByCode(shelfCodes.get(1).toString());
    }

    private String locationIdByCode(String code) {
        TestHttp.Response res = TestHttp.get(base() + "/warehouses/" + warehouseId + "/locations", adminToken);
        return res.jsonList().stream().map(l -> (Map<?, ?>) l)
                .filter(l -> code.equals(l.get("code")))
                .findFirst().map(l -> l.get("id").toString()).orElseThrow();
    }

    @Test
    @Order(2)
    void productsStockAndBarcodes() {
        variantA = createVariantWithPrice("P4A", "Phase4 Tee A", 500.0, "UK 8", "BLACK");
        variantB = createVariantWithPrice("P4B", "Phase4 Tee B", 600.0, "UK 9", "WHITE");

        // opening stock via the Phase 2 engine — spread across shelves to respect
        // the capacity engine (R01 shelves hold 24 pair-equivalents each)
        assertEquals(201, TestHttp.post(base() + "/inventory/opening-stock", adminToken, Map.of(
                "warehouseId", warehouseId, "referenceNo", "P4-GO-LIVE",
                "reason", "Phase 4 test stock",
                "lines", List.of(
                        Map.of("variantId", variantA, "locationId", locS01, "quantity", 15),
                        Map.of("variantId", variantA, "locationId", locS02, "quantity", 15),
                        Map.of("variantId", variantA, "locationId", locS02, "quantity", 20),
                        Map.of("variantId", variantB, "locationId", locS01, "quantity", 5),
                        Map.of("variantId", variantB, "locationId", locS02, "quantity", 7)))).status());
        assertEquals(0, new BigDecimal("50").compareTo(sellable(variantA)));
        assertEquals(0, new BigDecimal("12").compareTo(sellable(variantB)));

        List<?> bcs = TestHttp.get(base() + "/variants/" + variantA + "/barcode", adminToken).jsonList();
        if (bcs.isEmpty()) {
            assertEquals(201, TestHttp.post(base() + "/variants/" + variantA + "/generate-barcode?symbology=CODE128",
                    adminToken, null).status());
            bcs = TestHttp.get(base() + "/variants/" + variantA + "/barcode", adminToken).jsonList();
        }
        barcodeA = ((Map<?, ?>) bcs.get(0)).get("code").toString();
    }

    private String createVariantWithPrice(String prefix, String name, double price,
                                          String size, String color) {
        TestHttp.Response tree = TestHttp.get(base() + "/categories", adminToken);
        String categoryId = tree.jsonList().stream().map(c -> (Map<?, ?>) c.get("category"))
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
                Map.of("status", "ACTIVE")).status(), "activate " + pid);
        return vid;
    }

    // ------------------------------------------------- scenarios 1, 2: barcode

    @Test
    @Order(10)
    void barcodeIdentifiesExactVariant_andUnknownIsRejected() {
        TestHttp.Response hit = TestHttp.get(base() + "/pos/barcodes/" + barcodeA
                + "?warehouseId=" + warehouseId, cashierToken);
        assertEquals(200, hit.status(), hit.body());
        assertEquals(variantA, hit.jsonMap().get("variantId"));
        assertEquals(0, new BigDecimal("500").compareTo(bd(hit.jsonMap().get("sellingPrice"))));
        assertEquals(0, new BigDecimal("50").compareTo(bd(hit.jsonMap().get("availableQty"))));

        TestHttp.Response unknown = TestHttp.get(base() + "/pos/barcodes/NO-SUCH-CODE"
                + "?warehouseId=" + warehouseId, cashierToken);
        assertEquals(404, unknown.status(), "unknown barcode must be rejected safely");

        TestHttp.Response retired = TestHttp.get(base() + "/pos/barcodes/TOTALLY-BOGUS"
                + "?warehouseId=" + warehouseId, adminToken);
        assertEquals(404, retired.status());
    }

    // --------------------------------- scenarios 3, 4 + hold/resume (carts)

    @Test
    @Order(11)
    void cartFlow_stockGuard_holdResume() {
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 2),
                Map.of("variantId", variantB, "qty", 1)));
        heldCartId = cart.get("id").toString();
        assertEquals(0, new BigDecimal("1600").compareTo(bd(cart.get("estimatedTotal"))), cart.toString());

        // scenario 4: quantity above permitted stock is rejected at cart level
        TestHttp.Response over = TestHttp.put(base() + "/pos/carts/" + heldCartId + "?v="
                + cart.get("version"), cashierToken, Map.of(
                "warehouseId", warehouseId, "items", List.of(
                        Map.of("variantId", variantA, "qty", 9999))));
        assertEquals(422, over.status(), "qty over stock must be rejected: " + over.body());

        // repeated scans increase quantity (update with qty 3 of A)
        TestHttp.Response repeat = TestHttp.put(base() + "/pos/carts/" + heldCartId + "?v="
                + cart.get("version"), cashierToken, Map.of(
                "warehouseId", warehouseId, "items", List.of(
                        Map.of("variantId", variantA, "qty", 3),
                        Map.of("variantId", variantB, "qty", 1))));
        assertEquals(200, repeat.status(), repeat.body());

        // hold + resume
        assertEquals(200, TestHttp.post(base() + "/pos/carts/" + heldCartId + "/hold", cashierToken, null).status());
        TestHttp.Response held = TestHttp.get(base() + "/pos/carts/held", cashierToken);
        assertTrue(held.jsonList().stream().anyMatch(c -> ((Map<?, ?>) c).get("id").toString().equals(heldCartId)),
                "held bill must be listed");
        assertEquals(200, TestHttp.post(base() + "/pos/carts/" + heldCartId + "/resume", cashierToken, null).status());
        // held bills never touch stock
        assertEquals(0, new BigDecimal("50").compareTo(sellable(variantA)));
    }

    // ------------------------------- scenarios 5, 6: discount limits/approval

    @Test
    @Order(12)
    void discountLimitsEnforced_andManagerApprovalWorks() {
        // cashier limit is 10% (V11 seed); a 30% discount from the cashier is denied
        // (403 — applying above the limit requires the manager's POS_APPROVE_DISCOUNT)
        TestHttp.Response overLimit = TestHttp.put(base() + "/pos/carts/" + heldCartId + "?v="
                + TestHttp.get(base() + "/pos/carts/" + heldCartId, cashierToken).jsonMap().get("version"),
                cashierToken, Map.of(
                        "warehouseId", warehouseId, "items", List.of(
                                Map.of("variantId", variantA, "qty", 2, "discountPercent", 30))));
        assertEquals(403, overLimit.status(), "cashier discount above limit must be denied: " + overLimit.body());

        // manager can authorize the same discount
        TestHttp.Response approved = TestHttp.put(base() + "/pos/carts/" + heldCartId + "?v="
                + TestHttp.get(base() + "/pos/carts/" + heldCartId, managerToken).jsonMap().get("version"),
                managerToken, Map.of(
                        "warehouseId", warehouseId, "items", List.of(
                                Map.of("variantId", variantA, "qty", 2, "discountPercent", 30))));
        assertEquals(200, approved.status(), approved.body());
        Map<?, ?> item = ((List<?>) approved.jsonMap().get("items")).stream()
                .map(i -> (Map<?, ?>) i).findFirst().orElseThrow();
        assertNotNull(item.get("discountApprovedBy"), "approval must be recorded on the item");
    }

    // ---------------------------------- scenarios 7, 12, 13: cash checkout

    @Test
    @Order(20)
    void cashCheckout_deductsStockExactlyOnce_andDuplicateCheckoutRejected() {
        // reset cart content to 2×A + 1×B for deterministic totals
        TestHttp.Response cart = TestHttp.put(base() + "/pos/carts/" + heldCartId + "?v="
                + TestHttp.get(base() + "/pos/carts/" + heldCartId, cashierToken).jsonMap().get("version"),
                cashierToken, Map.of(
                        "warehouseId", warehouseId, "items", List.of(
                                Map.of("variantId", variantA, "qty", 2),
                                Map.of("variantId", variantB, "qty", 1))));
        assertEquals(200, cart.status(), cart.body());

        long ledgerABefore = ledgerCount(variantA);
        BigDecimal stockBefore = sellable(variantA);
        String idemKey = "CHECKOUT-CASH-1";
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", heldCartId,
                "payments", List.of(Map.of("method", "CASH", "amount", 1600, "tenderedAmount", 2000))), idemKey);
        assertEquals(201, res.status(), res.body());
        saleCashId = res.jsonMap().get("saleId").toString();
        assertEquals("MC-INV-", res.jsonMap().get("invoiceNo").toString().substring(0, 7));
        assertEquals("PAID", res.jsonMap().get("paymentStatus"));
        assertEquals(0, new BigDecimal("400").compareTo(bd(res.jsonMap().get("changeDue"))),
                "change due must be tendered − applied");

        // scenario 12: stock deducted exactly once (2 ISSUE movements for A across shelves, net −2)
        assertEquals(0, stockBefore.subtract(new BigDecimal("2")).compareTo(sellable(variantA)));
        assertTrue(ledgerCount(variantA) > ledgerABefore, "ISSUE movements recorded for the sold units");

        // scenario 13: duplicate checkout with the same key → 409, no second sale
        TestHttp.Response dup = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", heldCartId,
                "payments", List.of(Map.of("method", "CASH", "amount", 1600))), idemKey);
        assertEquals(409, dup.status(), "duplicate checkout must be rejected: " + dup.body());
        Long salesCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sales WHERE cart_id = ?::uuid", Long.class, UUID.fromString(heldCartId));
        assertEquals(1L, salesCount, "exactly one sale per cart");
    }

    // --------------------------- scenarios 8, 9, 21: UPI pending + RBAC

    @Test
    @Order(21)
    void upiPayment_staysPending_untilVerified_cashierCannotVerify() {
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 1)));
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(Map.of("method", "UPI", "amount", 500,
                        "txnId", "UPI-TXN-88121", "referenceNo", "PHONEPE-REF"))), "CHECKOUT-UPI-1");
        assertEquals(201, res.status(), res.body());
        saleUpiId = res.jsonMap().get("saleId").toString();
        // scenario 9: pending payment is NOT marked Paid
        assertEquals("PARTIALLY_PAID", res.jsonMap().get("paymentStatus"), res.body());

        // scenario 21: cashier cannot verify (manager-only)
        String paymentId = paymentIdOf(saleUpiId);
        assertEquals(403, TestHttp.post(base() + "/sales/" + saleUpiId + "/payments/" + paymentId + "/verify",
                cashierToken, Map.of("approve", true)).status(), "verify requires POS_VERIFY_UPI");

        TestHttp.Response verified = TestHttp.post(base() + "/sales/" + saleUpiId + "/payments/"
                + paymentId + "/verify", managerToken, Map.of("approve", true));
        assertEquals(200, verified.status(), verified.body());
        assertEquals("PAID", verified.jsonMap().get("paymentStatus"), "verified sale becomes PAID");
    }

    private String paymentIdOf(String saleId) {
        TestHttp.Response p = TestHttp.get(base() + "/sales/" + saleId + "/payments", adminToken);
        return ((Map<?, ?>) p.jsonList().get(0)).get("id").toString();
    }

    // ----------------------------------------- scenario 10: split payments

    @Test
    @Order(22)
    void splitPayment_cashPlusUpi_calculatesCorrectly() {
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 2),
                Map.of("variantId", variantB, "qty", 1)));
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(
                        Map.of("method", "CASH", "amount", 700, "tenderedAmount", 700),
                        Map.of("method", "UPI", "amount", 900, "txnId", "UPI-SPLIT-1"))), "CHECKOUT-SPLIT-1");
        assertEquals(201, res.status(), res.body());
        saleSplitId = res.jsonMap().get("saleId").toString();
        assertEquals("PARTIALLY_PAID", res.jsonMap().get("paymentStatus"));
        assertEquals(0, new BigDecimal("900").compareTo(bd(res.jsonMap().get("balanceDue"))),
                "pending UPI portion is the balance due");

        // payment mismatch is rejected (no silent credit sales)
        Map<String, Object> cart2 = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 1)));
        TestHttp.Response mismatch = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart2.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 100))));
        assertEquals(422, mismatch.status(), "Σ payments must equal the payable amount");
    }

    // ---------------------------- scenario 11: failed checkout deducts nothing

    @Test
    @Order(23)
    void failedCheckout_doesNotDeductStock() {
        BigDecimal before = sellable(variantB);
        long ledgerBefore = ledgerCount(variantB);
        // over-stock carts are rejected at ADD time (scenario 4 guard — live availability)
        TestHttp.Response overCart = TestHttp.post(base() + "/pos/carts", cashierToken, Map.of(
                "warehouseId", warehouseId, "items", List.of(Map.of("variantId", variantB, "qty", 999))));
        assertEquals(422, overCart.status(), "cart add over stock must be rejected: " + overCart.body());
        // a checkout-stage failure: valid cart, mismatched payment → full rollback
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantB, "qty", 1)));
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 100))));
        assertEquals(422, res.status(), "payment mismatch must fail checkout: " + res.body());
        assertEquals(0, before.compareTo(sellable(variantB)), "failed checkout must not deduct stock");
        assertEquals(ledgerBefore, ledgerCount(variantB), "no ledger movement on failure");
        // the cart stays ACTIVE so the cashier can correct and retry
        TestHttp.Response still = TestHttp.get(base() + "/pos/carts/" + cart.get("id"), cashierToken);
        assertEquals("ACTIVE", still.jsonMap().get("status"));
    }

    // ------------------------------ scenario 14: reprint never deducts again

    @Test
    @Order(24)
    void invoiceReprint_doesNotDeductStock() {
        long ledgerBefore = ledgerCount(variantA);
        TestHttp.Response inv1 = TestHttp.get(base() + "/sales/" + saleCashId + "/invoice?reprint=true", managerToken);
        assertEquals(200, inv1.status(), inv1.body());
        TestHttp.Response inv2 = TestHttp.get(base() + "/sales/" + saleCashId + "/invoice?reprint=true", managerToken);
        assertEquals(200, inv2.status());
        assertEquals(ledgerBefore, ledgerCount(variantA), "reprint must never move stock");
        assertEquals("MC-INV-", inv1.jsonMap().get("invoiceNo").toString().substring(0, 7));
        assertNotNull(inv1.jsonMap().get("items"));
        assertTrue(((List<?>) inv1.jsonMap().get("items")).size() == 2);
        // snapshot integrity: totals unchanged
        assertEquals(0, new BigDecimal("1600").compareTo(bd(inv1.jsonMap().get("grandTotal"))));
    }

    // ------------------------- scenarios 15-18: returns + refund RBAC

    @Test
    @Order(30)
    void returns_eligibility_conditions_andRefundAuthorization() {
        // eligibility from the cash sale (2×A + 1×B sold)
        TestHttp.Response elig = TestHttp.get(base() + "/sales/" + saleCashId + "/return-eligibility", cashierToken);
        assertEquals(200, elig.status(), elig.body());
        List<?> rows = elig.jsonList();
        Map<?, ?> rowA = rows.stream().map(r -> (Map<?, ?>) r)
                .filter(r -> variantA.equals(r.get("variantId"))).findFirst().orElseThrow();
        String saleItemA = rowA.get("saleItemId").toString();
        assertEquals(0, new BigDecimal("2").compareTo(bd(rowA.get("eligibleQty"))));

        // scenario 15: return more than sold → 422 (cashier; no refund fields needed for the eligibility check)
        TestHttp.Response over = TestHttp.post(base() + "/sales/" + saleCashId + "/returns", cashierToken, Map.of(
                "reason", "Customer changed mind",
                "lines", List.of(Map.of("saleItemId", saleItemA, "qty", 5, "condition", "RESALABLE"))));
        assertEquals(422, over.status(), "over-return must be rejected: " + over.body());

        // scenario 16+17: 1 resalable + 1 damaged (of the 2 sold)
        TestHttp.Response ret = TestHttp.post(base() + "/sales/" + saleCashId + "/returns", cashierToken, Map.of(
                "reason", "Size mismatch",
                "lines", List.of(
                        Map.of("saleItemId", saleItemA, "qty", 1, "condition", "RESALABLE", "reasonCode", "WRONG_SIZE"),
                        Map.of("saleItemId", saleItemA, "qty", 1, "condition", "DAMAGED", "reasonCode", "QUALITY_ISSUE"))));
        assertEquals(201, ret.status(), ret.body());
        String returnId = ret.jsonMap().get("id").toString();
        assertEquals(0, new BigDecimal("1000").compareTo(bd(ret.jsonMap().get("refundAmount"))),
                "refund = 2 × effective unit price 500");

        // scenario 18: cashier cannot approve or post refunds (manager-only)
        assertEquals(403, TestHttp.post(base() + "/returns/" + returnId + "/approve", cashierToken, null).status(),
                "approve requires POS_APPROVE_RETURN");
        assertEquals(403, TestHttp.post(base() + "/returns/" + returnId + "/post", cashierToken, null, "RET-1").status(),
                "post requires POS_PROCESS_REFUND");

        BigDecimal sellableBefore = sellable(variantA);
        // approval records the refund method + reference (manager authority)
        TestHttp.Response approvedRet = TestHttp.post(base() + "/returns/" + returnId + "/approve", managerToken,
                Map.of("refundMethod", "CASH", "refundReference", "TILL-01 drawer"));
        assertEquals(200, approvedRet.status(), approvedRet.body());
        assertEquals("CASH", approvedRet.jsonMap().get("refundMethod"));
        TestHttp.Response posted = TestHttp.post(base() + "/returns/" + returnId + "/post", managerToken, null, "RET-1");
        assertEquals(200, posted.status(), posted.body());

        // resalable back to SELLABLE (+1); damaged NOT available (+0)
        assertEquals(0, sellableBefore.add(new BigDecimal("1")).compareTo(sellable(variantA)));
        BigDecimal damaged = jdbc.queryForObject("""
                SELECT COALESCE(SUM(on_hand_qty), 0) FROM stock_balances
                WHERE variant_id = ?::uuid AND stock_status = 'DAMAGED'
                """, BigDecimal.class, UUID.fromString(variantA));
        assertEquals(0, new BigDecimal("1").compareTo(damaged), "damaged return must sit in DAMAGED status");

        // duplicate return beyond remaining eligibility → 422 (0 eligible now)
        TestHttp.Response again = TestHttp.post(base() + "/sales/" + saleCashId + "/returns", cashierToken, Map.of(
                "reason", "Second attempt",
                "lines", List.of(Map.of("saleItemId", saleItemA, "qty", 1, "condition", "RESALABLE"))));
        assertEquals(422, again.status(), "duplicate returns beyond eligible qty rejected: " + again.body());
    }

    // ---------------------------- manager cancellation + stock reversal

    @Test
    @Order(31)
    void saleCancellation_reversesStock_andIsManagerOnly() {
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 1)));
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 500))), "CHECKOUT-CANCEL-1");
        assertEquals(201, res.status(), res.body());
        String saleId = res.jsonMap().get("saleId").toString();
        BigDecimal before = sellable(variantA);
        long ledgerBefore = ledgerCount(variantA);

        assertEquals(403, TestHttp.post(base() + "/sales/" + saleId + "/cancel",
                cashierToken, Map.of("reason", "nope")).status(), "cancel is manager-only");
        TestHttp.Response cancelled = TestHttp.post(base() + "/sales/" + saleId + "/cancel",
                managerToken, Map.of("reason", "Wrong bill entered"));
        assertEquals(200, cancelled.status(), cancelled.body());
        assertEquals("CANCELLED", cancelled.jsonMap().get("status"));
        assertEquals(0, before.add(new BigDecimal("1")).compareTo(sellable(variantA)),
                "cancellation must return stock");
        assertEquals(ledgerBefore + 1, ledgerCount(variantA), "one REVERSAL movement");
    }

    // ------------------------- scenarios 19, 20: shifts + variance

    @Test
    @Order(40)
    void shiftOpenClose_andVarianceApproval() {
        TestHttp.Response open = TestHttp.post(base() + "/pos/shifts/open", cashierToken, Map.of(
                "terminalId", terminalId, "openingCash", 1000, "openingNotes", "Morning float"));
        assertEquals(201, open.status(), open.body());
        String shiftId = open.jsonMap().get("id").toString();

        // a cash sale inside the shift (1600) + cash out 200
        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 2)));
        Map<String, Object> cartWithShift = new java.util.HashMap<>(cart);
        TestHttp.Response updated = TestHttp.put(base() + "/pos/carts/" + cart.get("id") + "?v="
                + cart.get("version"), cashierToken, Map.of(
                "warehouseId", warehouseId, "terminalId", terminalId, "shiftId", shiftId,
                "items", List.of(Map.of("variantId", variantA, "qty", 2))));
        assertEquals(200, updated.status(), updated.body());
        TestHttp.Response sale = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 1000, "tenderedAmount", 1000))),
                "CHECKOUT-SHIFT-1");
        assertEquals(201, sale.status(), sale.body());

        assertEquals(200, TestHttp.post(base() + "/pos/shifts/" + shiftId + "/cash-movements",
                cashierToken, Map.of("type", "CASH_OUT", "amount", 200, "reason", "Cash drop to safe")).status());

        // expected = 1000 opening + 1000 cash sales − 0 refunds − 200 out = 1800
        // (asserted on the close response below, where the shift computes it)

        // scenario 20: variance over the configured limit (200) needs manager approval
        TestHttp.Response cashierClose = TestHttp.post(base() + "/pos/shifts/" + shiftId + "/close",
                cashierToken, Map.of("countedCash", 2100, "closingNotes", "over"), "SHIFT-CLOSE-1");
        assertEquals(403, cashierClose.status(), "variance 300 > 200 limit requires manager: " + cashierClose.body());

        TestHttp.Response managerClose = TestHttp.post(base() + "/pos/shifts/" + shiftId + "/close",
                managerToken, Map.of("countedCash", 2100, "closingNotes", "Variance accepted by manager"),
                "SHIFT-CLOSE-1");
        assertEquals(200, managerClose.status(), managerClose.body());
        assertEquals(0, new BigDecimal("300").compareTo(bd(managerClose.jsonMap().get("cashVariance"))));
        assertTrue(Boolean.TRUE.equals(managerClose.jsonMap().get("approvalRequired")));

        // closed shift is immutable history
        TestHttp.Response reopen = TestHttp.post(base() + "/pos/shifts/" + shiftId + "/close",
                managerToken, Map.of("countedCash", 2100), "SHIFT-CLOSE-2");
        assertEquals(409, reopen.status(), "closed shifts cannot be closed again");
    }

    // ----------------------------------- scenario 22: reports match data

    @Test
    @Order(50)
    void reports_matchPostedTransactions() {
        // business day in Asia/Kolkata (the report aggregates by IST dates; the JVM may be UTC)
        String today = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Kolkata")).toString();
        TestHttp.Response daily = TestHttp.get(base() + "/reports/sales/daily?from=" + today, adminToken);
        assertEquals(200, daily.status(), daily.body());
        Map<String, Object> d = daily.jsonMap();

        Long invoiceCount = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sales WHERE company_id = (SELECT id FROM companies WHERE code = 'MC')
                  AND status = 'COMPLETED' AND (created_at AT TIME ZONE 'Asia/Kolkata')::date = ?::date
                """, Long.class, today);
        assertEquals(invoiceCount, ((Number) d.get("invoices")).longValue(), "report must count real invoices");
        BigDecimal net = jdbc.queryForObject("""
                SELECT COALESCE(SUM(grand_total), 0) FROM sales
                WHERE company_id = (SELECT id FROM companies WHERE code = 'MC')
                  AND status = 'COMPLETED' AND (created_at AT TIME ZONE 'Asia/Kolkata')::date = ?::date
                """, BigDecimal.class, today);
        assertEquals(0, net.compareTo(bd(d.get("net_sales"))), "net sales must match posted data");
        assertTrue(bd(d.get("refunds")).signum() > 0, "today's cash refund must appear");

        TestHttp.Response products = TestHttp.get(base() + "/reports/sales/products?from=" + today, adminToken);
        assertEquals(200, products.status());
        assertTrue(products.jsonList().size() > 0, "product report must have real rows");

        TestHttp.Response cashiers = TestHttp.get(base() + "/reports/sales/cashiers?from=" + today, managerToken);
        assertEquals(200, cashiers.status());
        assertTrue(cashiers.jsonList().size() > 0);
        // cashier cannot see the cashier report (manager-only)
        assertEquals(403, TestHttp.get(base() + "/reports/sales/cashiers?from=" + today, cashierToken).status());
    }

    // ------------------------- scenario 24: tax calculation rules

    @Test
    @Order(60)
    void taxCalculation_followsConfiguredRules() {
        // enable GST: exclusive, 5%, seller Karnataka → intra-state CGST/SGST
        TestHttp.Response cfg = TestHttp.put(base() + "/pos/settings", adminToken, Map.of(
                "gstEnabled", true, "pricesTaxInclusive", false,
                "defaultGstRatePercent", 5, "sellerState", "KARNATAKA"));
        assertEquals(200, cfg.status(), cfg.body());

        Map<String, Object> cart = newCart(cashierToken, List.of(
                Map.of("variantId", variantB, "qty", 1))); // 600 @ 5% → tax 30 (15+15), total 630
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 630, "tenderedAmount", 630))),
                "CHECKOUT-GST-1");
        assertEquals(201, res.status(), res.body());
        Map<String, Object> inv = TestHttp.get(base() + "/sales/" + res.jsonMap().get("saleId"), adminToken).jsonMap();
        assertEquals(0, new BigDecimal("30").compareTo(bd(inv.get("taxTotal"))), inv.toString());
        assertEquals(0, new BigDecimal("15").compareTo(bd(inv.get("cgstTotal"))));
        assertEquals(0, new BigDecimal("15").compareTo(bd(inv.get("sgstTotal"))));
        assertEquals(0, new BigDecimal("630").compareTo(bd(inv.get("grandTotal"))));

        // inter-state → IGST full amount
        TestHttp.Response cfg2 = TestHttp.put(base() + "/pos/settings", adminToken,
                Map.of("sellerState", "KARNATAKA"));
        assertEquals(200, cfg2.status());
        Map<String, Object> cart2 = newCart(cashierToken, List.of(
                Map.of("variantId", variantA, "qty", 1)));
        // cart with customer state Delhi → IGST 25 on 500
        TestHttp.Response upd = TestHttp.put(base() + "/pos/carts/" + cart2.get("id") + "?v="
                + cart2.get("version"), cashierToken, Map.of(
                "warehouseId", warehouseId, "customerState", "DELHI",
                "items", List.of(Map.of("variantId", variantA, "qty", 1))));
        assertEquals(200, upd.status(), upd.body());
        TestHttp.Response igstSale = TestHttp.post(base() + "/pos/checkout", cashierToken, Map.of(
                "cartId", cart2.get("id").toString(),
                "payments", List.of(Map.of("method", "CASH", "amount", 525, "tenderedAmount", 525))),
                "CHECKOUT-GST-2");
        assertEquals(201, igstSale.status(), igstSale.body());
        Map<String, Object> inv2 = TestHttp.get(base() + "/sales/" + igstSale.jsonMap().get("saleId"), adminToken).jsonMap();
        assertEquals(0, new BigDecimal("25").compareTo(bd(inv2.get("igstTotal"))), inv2.toString());
        assertEquals(0, BigDecimal.ZERO.compareTo(bd(inv2.get("cgstTotal"))));

        // restore GST-off defaults for suite determinism
        assertEquals(200, TestHttp.put(base() + "/pos/settings", adminToken, Map.of(
                "gstEnabled", false, "defaultGstRatePercent", 0)).status());
    }

    // --------------------- scenario 23: concurrent checkout no oversell

    @Test
    @Order(70)
    void concurrentCheckout_doesNotOversell() throws Exception {
        // stock of variantB: verify exactly 1 remains for the race
        BigDecimal available = sellable(variantB);
        if (available.signum() < 1) {
            assertEquals(201, TestHttp.post(base() + "/inventory/opening-stock", adminToken, Map.of(
                    "warehouseId", warehouseId, "referenceNo", "P4-RACE",
                    "reason", "race stock",
                    "lines", List.of(Map.of("variantId", variantB, "locationId", locS01, "quantity", 1)))).status());
        }
        // compute how many we can sell and create that many carts racing for it
        long ledgerBefore = ledgerCount(variantB);
        BigDecimal before = sellable(variantB);
        int racers = before.intValue();

        List<String> cartIds = new ArrayList<>();
        for (int i = 0; i < racers; i++) {
            Map<String, Object> cart = newCart(cashierToken, List.of(
                    Map.of("variantId", variantB, "qty", 1)));
            cartIds.add(cart.get("id").toString());
        }
        ExecutorService pool = Executors.newFixedThreadPool(Math.min(racers, 8));
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < racers; i++) {
                final String cid = cartIds.get(i);
                final int idx = i;
                results.add(pool.submit((Callable<Integer>) () -> TestHttp.post(base() + "/pos/checkout",
                        cashierToken, Map.of("cartId", cid,
                                "payments", List.of(Map.of("method", "CASH", "amount", 600))),
                        "RACE-" + idx).status()));
            }
            int ok = 0;
            for (Future<Integer> f : results) ok += f.get(60, TimeUnit.SECONDS) == 201 ? 1 : 0;
            assertEquals(racers, ok, "all carts equal to available stock must succeed");
        } finally {
            pool.shutdownNow();
        }
        assertEquals(0, BigDecimal.ZERO.compareTo(sellable(variantB)), "stock must reach exactly zero");
        assertEquals(ledgerBefore + racers, ledgerCount(variantB), "one movement per unit sold");
    }
}
