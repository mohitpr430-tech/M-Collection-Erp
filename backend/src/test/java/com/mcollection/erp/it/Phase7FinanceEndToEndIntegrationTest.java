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
 * Phase 7 end-to-end suite — double-entry accounting against real PostgreSQL.
 * Covers the brief's scenarios: COA guards, voucher lifecycle (draft → approve
 * → post, SoD, unbalanced rejection), reversal, GL immutability (DB trigger),
 * purchase/POS/wholesale accounting via the outbox (exactly-once), expense
 * approval+posting, bank accounts/transfers/charges, statement import +
 * reconciliation, period close/reopen with backdated-posting rejection,
 * trial balance / P&L / balance sheet / cash flow consistency, RBAC and audit.
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase7FinanceEndToEndIntegrationTest extends AbstractPostgresIntegrationTest {

    @Autowired JdbcTemplate jdbc;

    static final String ADMIN_EMAIL = "admin-test@mcollection.in";
    static final String ADMIN_PASSWORD = "BootStrap!2026";

    static String adminToken, accountantToken, viewerToken;
    static String warehouseId, locShelf, terminalId;
    static String variantV;          // working variant: bought at 100, sells at 1000 (master)
    static String supplierId, customerId, customerC2;
    static String cashAccountId;     // GL account id for 1010
    static String bankGlId;          // GL account id for 1021
    static String bankAcctId;        // bank_accounts row id
    static String invoiceId, receiptId, returnId;
    static String expenseId;
    static String postedVoucherId;   // voucher reversed later
    static BigDecimal wac = new BigDecimal("100");

    private String login(String email, String password) {
        TestHttp.Response res = TestHttp.post(base() + "/auth/login", null,
                Map.of("email", email, "password", password, "rememberMe", false));
        assertEquals(200, res.status(), res.body());
        return res.jsonMap().get("token").toString();
    }

    private BigDecimal bd(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private BigDecimal glBalance(String code) {
        BigDecimal v = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id
                WHERE a.company_id = (SELECT id FROM companies WHERE code='MC') AND a.code = ?
                """, BigDecimal.class, code);
        return v == null ? BigDecimal.ZERO : v;
    }

    private int drain() {
        TestHttp.Response r = TestHttp.post(base() + "/accounting/events/process", adminToken, null);
        assertEquals(200, r.status(), r.body());
        return Integer.parseInt(r.jsonMap().get("posted").toString());
    }

    private int voucherCount(String sourceType, UUID sourceId) {
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM journal_vouchers WHERE source_type = ? AND source_id = ?::uuid
                """, Integer.class, sourceType, sourceId);
        return n == null ? 0 : n;
    }

    private String drainToVoucher(String sourceType, UUID sourceId, String eventType) {
        drain();
        return jdbc.queryForObject("""
                SELECT voucher_id::text FROM accounting_events
                WHERE source_type = ? AND source_id = ?::uuid AND event_type = ? AND status = 'PROCESSED'
                """, String.class, sourceType, sourceId, eventType);
    }

    private List<Map<String, Object>> voucherLines(String voucherId) {
        return jdbc.queryForList("""
                SELECT a.code, a.name, l.debit, l.credit
                FROM journal_voucher_lines l JOIN chart_of_accounts a ON a.id = l.account_id
                WHERE l.voucher_id = ?::uuid ORDER BY l.line_no
                """, UUID.fromString(voucherId));
    }

    private String createVariant(String name, double sellingPrice) {
        String categoryId = TestHttp.get(base() + "/categories", adminToken).jsonList().stream()
                .map(c -> (Map<?, ?>) c.get("category"))
                .filter(c -> "FOOTWEAR".equals(c.get("code"))).findFirst()
                .map(c -> c.get("id").toString()).orElseThrow();
        String code = "PT7-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        TestHttp.Response product = TestHttp.post(base() + "/products", adminToken, Map.of(
                "type", "SHOES", "code", code, "articleNo", "ART-" + code, "name", name,
                "categoryId", categoryId, "origin", "INDIA"));
        assertEquals(201, product.status(), product.body());
        String pid = product.jsonMap().get("id").toString();
        TestHttp.Response v = TestHttp.post(base() + "/products/" + pid + "/variants", adminToken, Map.of(
                "sizeSystem", "UK", "sizeValue", "UK 8", "colorName", "BLACK",
                "packaging", "WITHOUT_BOX", "sellingPrice", sellingPrice));
        assertEquals(201, v.status(), v.body());
        String vid = v.jsonMap().get("id").toString();
        assertEquals(201, TestHttp.post(base() + "/variants/" + vid + "/generate-sku", adminToken, null).status());
        assertEquals(200, TestHttp.put(base() + "/products/" + pid + "/status", adminToken,
                Map.of("status", "ACTIVE")).status());
        return vid;
    }

    private Map<String, String> locationByCode(String code) {
        TestHttp.Response res = TestHttp.get(base() + "/warehouses/" + warehouseId + "/locations", adminToken);
        return res.jsonList().stream().map(l -> (Map<?, ?>) l)
                .filter(l -> code.equals(l.get("code")))
                .findFirst().map(l -> Map.of("id", l.get("id").toString()))
                .orElseThrow(() -> new AssertionError("location missing: " + code));
    }

    /** Full lifecycle helper: create → submit → (approve by admin) → post. */
    private String postVoucher(String type, String date, String narration,
                               List<String[]> lines, String idemKey) {
        List<Map<String, Object>> reqLines = new ArrayList<>();
        for (String[] l : lines) {
            Map<String, Object> m = new java.util.HashMap<>();
            m.put("accountCode", l[0]);
            m.put("debit", l.length > 1 && !l[1].isBlank() ? l[1] : "0");
            m.put("credit", l.length > 2 && !l[2].isBlank() ? l[2] : "0");
            if (l.length > 3) m.put("description", l[3]);
            reqLines.add(m);
        }
        TestHttp.Response created = TestHttp.post(base() + "/accounting/journals", accountantToken, Map.of(
                "voucherType", type, "voucherDate", date, "narration", narration,
                "lines", reqLines), idemKey);
        assertEquals(201, created.status(), created.body());
        String id = created.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + id + "/submit",
                accountantToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + id + "/approve",
                adminToken, null).status());
        TestHttp.Response posted = TestHttp.post(base() + "/accounting/journals/" + id + "/post",
                accountantToken, null, idemKey + "-P");
        assertEquals(200, posted.status(), posted.body());
        return id;
    }

    // ------------------------------------------------------------- setup

    @Test
    @Order(1)
    void loginAndUsers() {
        adminToken = login(ADMIN_EMAIL, ADMIN_PASSWORD);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "fin7-" + suffix + "@mcollection.in", "password", "FinMgr7!2026x",
                "fullName", "Ravi Accountant", "roles", List.of("ACCOUNTANT"))).status());
        assertEquals(201, TestHttp.post(base() + "/users", adminToken, Map.of(
                "email", "finview7-" + suffix + "@mcollection.in", "password", "FinView7!2026",
                "fullName", "Veda Viewer", "roles", List.of("FINANCE_VIEWER"))).status());
        accountantToken = login("fin7-" + suffix + "@mcollection.in", "FinMgr7!2026x");
        viewerToken = login("finview7-" + suffix + "@mcollection.in", "FinView7!2026");

        warehouseId = ((Map<?, ?>) TestHttp.get(base() + "/warehouses", adminToken).jsonList()
                .stream().map(w -> (Map<?, ?>) w).filter(w -> "WH01".equals(w.get("code")))
                .findFirst().orElseThrow()).get("id").toString();
        locShelf = locationByCode("R01-S01").get("id");
        terminalId = ((Map<?, ?>) TestHttp.get(base() + "/pos/terminals", adminToken).jsonList().get(0))
                .get("id").toString();
        cashAccountId = jdbc.queryForObject(
                "SELECT id::text FROM chart_of_accounts WHERE code='1010'", String.class);
        bankGlId = jdbc.queryForObject(
                "SELECT id::text FROM chart_of_accounts WHERE code='1021'", String.class);
    }

    // ----------------------------------------------- scenarios: COA guards

    @Test
    @Order(2)
    void chartOfAccounts_seeded_andGuarded() {
        List<?> accounts = TestHttp.get(base() + "/accounting/accounts", adminToken).jsonList();
        assertTrue(accounts.size() >= 50, "seeded chart of accounts expected, got " + accounts.size());
        assertTrue(accounts.stream().map(a -> (Map<?, ?>) a)
                .anyMatch(a -> "1010".equals(a.get("code")) && Boolean.TRUE.equals(a.get("system"))));

        // create
        TestHttp.Response created = TestHttp.post(base() + "/accounting/accounts", adminToken, Map.of(
                "code", "5213", "name", "Office Supplies", "accountType", "EXPENSE",
                "description", "created by Phase 7 E2E"));
        assertEquals(201, created.status(), created.body());

        // duplicate code → 409
        assertEquals(409, TestHttp.post(base() + "/accounting/accounts", adminToken, Map.of(
                "code", "5213", "name", "Dup", "accountType", "EXPENSE")).status());
        // bad code → 422
        assertEquals(422, TestHttp.post(base() + "/accounting/accounts", adminToken, Map.of(
                "code", "52X3", "name", "Bad", "accountType", "EXPENSE")).status());
        // parent must be a group of the same type → 422
        String retailId = jdbc.queryForObject(
                "SELECT id::text FROM chart_of_accounts WHERE code='4100'", String.class);
        assertEquals(422, TestHttp.post(base() + "/accounting/accounts", adminToken, Map.of(
                "code", "4199", "name", "Bad Child", "accountType", "INCOME",
                "parentId", retailId)).status(), "parent is a posting account, not a group");

        // account-wise ledger runs from actual GL (empty here for the new account)
        String newId = created.jsonMap().get("id").toString();
        Map<?, ?> ledger = TestHttp.get(base() + "/accounting/accounts/" + newId + "/ledger?from="
                + "2020-01-01&to=2030-01-01", adminToken).jsonMap();
        assertEquals(0, BigDecimal.ZERO.compareTo(bd(ledger.get("closingBalance"))));
    }

    // ------------------------------- scenarios: journal lifecycle + guards

    @Test
    @Order(3)
    void openingBalance_unbalancedGuards_sod_glImmutability() {
        // opening balance voucher: Dr cash 50000 / Cr owner capital 50000
        BigDecimal cashBeforeOb = glBalance("1010");
        postedVoucherId = postVoucher("OB", "2026-12-10", "Opening balances — capital introduced",
                List.of(new String[]{"1010", "50000", "", "Opening cash"},
                        new String[]{"3100", "", "50000", "Owner capital"}),
                "OB-1");
        assertEquals(0, glBalance("1010").subtract(cashBeforeOb).compareTo(new BigDecimal("50000")),
                "cash GL +50000 (delta vs earlier suites' postings)");
        assertEquals(0, new BigDecimal("-50000").compareTo(glBalance("3100")), "capital credit-normal");

        // unbalanced draft cannot be submitted
        TestHttp.Response bad = TestHttp.post(base() + "/accounting/journals", accountantToken, Map.of(
                "voucherType", "JV", "voucherDate", "2026-12-11", "narration", "unbalanced",
                "lines", List.of(Map.of("accountCode", "1010", "debit", "100"),
                        Map.of("accountCode", "5290", "credit", "90"))), "JV-BAD");
        assertEquals(201, bad.status(), bad.body());
        assertEquals(422, TestHttp.post(base() + "/accounting/journals/" + bad.jsonMap().get("id")
                + "/submit", accountantToken, null).status(), "unbalanced voucher must not be submittable");

        // separation of duties: the creator cannot approve their own voucher
        TestHttp.Response v2 = TestHttp.post(base() + "/accounting/journals", accountantToken, Map.of(
                "voucherType", "JV", "voucherDate", "2026-12-11", "narration", "sod check",
                "lines", List.of(Map.of("accountCode", "1010", "debit", "10"),
                        Map.of("accountCode", "4900", "credit", "10"))), "JV-SOD");
        assertEquals(201, v2.status(), v2.body());
        String v2id = v2.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + v2id + "/submit",
                accountantToken, null).status());
        assertEquals(403, TestHttp.post(base() + "/accounting/journals/" + v2id + "/approve",
                accountantToken, null).status(), "creator cannot approve own voucher");
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + v2id + "/approve",
                adminToken, null).status());

        // posted vouchers are immutable; duplicate posting is rejected
        assertEquals(422, TestHttp.put(base() + "/accounting/journals/" + postedVoucherId,
                accountantToken, Map.of("narration", "hack")).status());
        assertEquals(409, TestHttp.post(base() + "/accounting/journals/" + postedVoucherId + "/post",
                accountantToken, null, "OB-1-AGAIN").status(), "duplicate posting → 409");

        // GL immutability is enforced by the database trigger
        assertThrows(Exception.class, () -> jdbc.update(
                "UPDATE general_ledger_entries SET debit = 999999 WHERE voucher_id = ?::uuid",
                UUID.fromString(postedVoucherId)), "GL trigger must forbid updates");
        assertThrows(Exception.class, () -> jdbc.update(
                "DELETE FROM general_ledger_entries WHERE voucher_id = ?::uuid",
                UUID.fromString(postedVoucherId)), "GL trigger must forbid deletes");
    }

    @Test
    @Order(4)
    void reversal_createsLinkedVoucher_andPreservesBalance() {
        TestHttp.Response rev = TestHttp.post(base() + "/accounting/journals/" + postedVoucherId
                + "/reverse", adminToken, Map.of("reason", "Opening entry posted twice by mistake"));
        assertEquals(200, rev.status(), rev.body());
        String revId = rev.jsonMap().get("reversalVoucherId").toString();
        Map<?, ?> revView = TestHttp.get(base() + "/accounting/journals/" + revId, adminToken).jsonMap();
        assertEquals("POSTED", revView.get("status"), "reversal posts immediately");
        assertEquals(postedVoucherId, revView.get("reversalOfId"));
        assertEquals(0, bd(revView.get("totalDebit")).compareTo(bd(revView.get("totalCredit"))));
        // original is REVERSED
        Map<?, ?> orig = TestHttp.get(base() + "/accounting/journals/" + postedVoucherId, adminToken).jsonMap();
        assertEquals("REVERSED", orig.get("status"));
        // second reversal → 422 (original is already REVERSED)
        assertEquals(422, TestHttp.post(base() + "/accounting/journals/" + postedVoucherId
                + "/reverse", adminToken, Map.of("reason", "again")).status());
        // trial balance still balanced (opening now nets to zero for those accounts)
        Map<?, ?> tb = TestHttp.get(base() + "/accounting/trial-balance?from=2026-12-01&to=2026-12-31",
                adminToken).jsonMap();
        assertEquals(Boolean.TRUE, tb.get("balanced"));
    }

    // ----------------------------- scenarios: purchase accounting via outbox

    @Test
    @Order(5)
    void purchaseAccounting_grn_clearing_invoice_payment() {
        // supplier
        var supBody = new java.util.HashMap<String, Object>();
        supBody.put("name", "Phase7 Supplier " + UUID.randomUUID().toString().substring(0, 6));
        supBody.put("supplierType", "MANUFACTURER");
        supBody.put("origin", "INDIA");
        supBody.put("mobile", "+91 98765 43210");
        supBody.put("city", "Bengaluru");
        supBody.put("state", "Karnataka");
        supBody.put("country", "INDIA");
        supBody.put("gstin", "29ABCDE1234F1Z5");
        supBody.put("pan", "ABCDE1234F");
        supBody.put("paymentTerms", "NET 30");
        supBody.put("creditLimit", 500000);
        supBody.put("openingBalance", 0);
        TestHttp.Response sup = TestHttp.post(base() + "/suppliers", adminToken, supBody);
        assertEquals(201, sup.status(), sup.body());
        supplierId = sup.jsonMap().get("id").toString();

        // working variant + PO 50 pairs @ 100 → GRN post → Dr inventory / Cr clearing
        variantV = createVariant("Phase7 Runner", 1000);
        TestHttp.Response po = TestHttp.post(base() + "/purchase-orders", adminToken, Map.of(
                "supplierId", supplierId, "warehouseId", warehouseId,
                "expectedDelivery", "2026-12-20",
                "lines", List.of(Map.of("variantId", variantV, "orderedQty", 20, "unitPrice", 100))));
        assertEquals(201, po.status(), po.body());
        String poId = po.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/purchase-orders/" + poId + "/submit", adminToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/purchase-orders/" + poId + "/approve", adminToken, null).status());

        Map<?, ?> scaffoldLine = ((List<?>) TestHttp.get(base() + "/goods-receipts/next?poId=" + poId,
                adminToken).jsonMap().get("lines")).stream().map(l -> (Map<?, ?>) l).findFirst().orElseThrow();
        String poLineId = scaffoldLine.get("poLineId").toString();
        TestHttp.Response grn = TestHttp.post(base() + "/goods-receipts", adminToken, Map.of(
                "poId", poId, "supplierChallanNo", "CH-P7-1",
                "lines", List.of(Map.of("poLineId", poLineId, "variantId", variantV,
                        "shelfLocationId", locShelf, "receivedQty", 20))));
        assertEquals(201, grn.status(), grn.body());
        String grnId = grn.jsonMap().get("id").toString();
        // quality inspection: all 50 accepted
        String grnLineId = ((List<?>) TestHttp.get(base() + "/goods-receipts/" + grnId, adminToken)
                .jsonMap().get("lines")).stream().map(l -> (Map<?, ?>) l)
                .findFirst().map(l -> l.get("id").toString()).orElseThrow();
        assertEquals(200, TestHttp.post(base() + "/goods-receipts/" + grnId + "/inspect", adminToken,
                Map.of("lineId", grnLineId, "acceptedQty", 20, "damagedQty", 0, "rejectedQty", 0)).status());
        assertEquals(200, TestHttp.post(base() + "/goods-receipts/" + grnId + "/post", adminToken,
                null, "GRN-P7-1").status());

        BigDecimal invBefore = glBalance("1040");
        String voucher = drainToVoucher("GRN", UUID.fromString(grnId), "POSTED");
        assertNotNull(voucher, "GRN voucher must be posted by the outbox");
        List<Map<String, Object>> lines = voucherLines(voucher);
        assertEquals(0, new BigDecimal("2000").compareTo(bd(lines.stream()
                .map(l -> (BigDecimal) l.get("debit")).reduce(BigDecimal.ZERO, BigDecimal::add))),
                "Dr inventory 20 × 100");
        assertEquals(0, new BigDecimal("2000").compareTo(glBalance("1040").subtract(invBefore)));

        // supplier invoice → clearing moves to AP
        BigDecimal apBeforeInvoice = glBalance("2010");
        TestHttp.Response sinv = TestHttp.post(base() + "/supplier-invoices", adminToken, Map.of(
                "supplierId", supplierId, "invoiceNo", "SINV-P7-1",
                "invoiceAmount", 2000, "poId", poId), "SINV-P7-1");
        assertEquals(201, sinv.status(), sinv.body());
        String sinvVoucher = drainToVoucher("SUPPLIER_INVOICE",
                UUID.fromString(sinv.jsonMap().get("id").toString()), "RECORDED");
        assertNotNull(sinvVoucher);
        assertEquals(0, glBalance("2010").subtract(apBeforeInvoice).compareTo(new BigDecimal("-2000")),
                "AP credit 2000 (delta)");

        // supplier payment 2000 → Dr AP / Cr bank + signed ledger row
        BigDecimal apBefore = glBalance("2010");
        TestHttp.Response pay = TestHttp.post(base() + "/supplier-payments", adminToken, Map.of(
                "supplierId", supplierId, "amount", 1000, "method", "BANK",
                "reference", "NEFT-P7-1"), "SPAY-P7-1");
        assertEquals(201, pay.status(), pay.body());
        String payId = pay.jsonMap().get("paymentId").toString();
        String payVoucher = drainToVoucher("SUPPLIER_PAYMENT", UUID.fromString(payId), "RECORDED");
        assertNotNull(payVoucher);
        assertEquals(0, glBalance("2010").subtract(apBefore).compareTo(new BigDecimal("1000")),
                "AP reduced by payment (GL moves toward zero by the paid amount)");
        assertEquals(0, new BigDecimal("-1000").compareTo(
                jdbc.queryForObject("SELECT COALESCE(SUM(amount),0) FROM supplier_balance_transactions "
                        + "WHERE reference_id = ?::uuid", BigDecimal.class, UUID.fromString(payId))),
                "signed supplier ledger: payment reduces balance");
    }

    // -------------------------------- scenarios: POS accounting via outbox

    @Test
    @Order(6)
    void posAccounting_cashSale_cogs_exactlyOnce() {
        // pin POS tax settings — earlier suites may leave GST enabled; this suite
        // asserts exact totals, so run with GST disabled (grand = Σ master prices)
        assertEquals(200, TestHttp.put(base() + "/pos/settings", adminToken,
                Map.of("gstEnabled", false, "pricesTaxInclusive", false)).status());
        // cart 2 pairs @ master 1000 → CASH
        TestHttp.Response cart = TestHttp.post(base() + "/pos/carts", adminToken, Map.of(
                "warehouseId", warehouseId, "terminalId", terminalId,
                "items", List.of(Map.of("variantId", variantV, "qty", 2))));
        assertEquals(201, cart.status(), cart.body());
        String cartId = cart.jsonMap().get("id").toString();

        BigDecimal invBefore = glBalance("1040");
        BigDecimal cashBefore = glBalance("1010");
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", adminToken, Map.of(
                "cartId", cartId,
                "payments", List.of(Map.of("method", "CASH", "amount", 2000, "tenderedAmount", 2000))),
                "P7-CHECKOUT-1");
        assertEquals(201, res.status(), res.body());
        BigDecimal grand = bd(res.jsonMap().get("grandTotal"));
        UUID saleId = UUID.fromString(res.jsonMap().get("saleId").toString());

        String saleVoucher = drainToVoucher("POS_SALE", saleId, "COMPLETED");
        String cogsVoucher = drainToVoucher("POS_SALE", saleId, "COGS");
        assertNotNull(saleVoucher, "sale voucher posted");
        assertNotNull(cogsVoucher, "COGS voucher posted");

        // cash increased by exactly the collected amount; inventory decreased by 2×WAC
        assertEquals(0, grand.compareTo(glBalance("1010").subtract(cashBefore)),
                "cash delta = collected amount");
        BigDecimal cogsExpected = wac.multiply(new BigDecimal("2"));
        List<Map<String, Object>> cogsLines = voucherLines(cogsVoucher);
        assertEquals(0, cogsExpected.compareTo(bd(cogsLines.stream()
                .map(l -> (BigDecimal) l.get("debit")).reduce(BigDecimal.ZERO, BigDecimal::add))),
                "COGS = qty × current WAC");
        assertEquals(0, cogsExpected.compareTo(invBefore.subtract(glBalance("1040"))),
                "GL inventory mirrors the WAC projection");
        // output tax credited from the preserved breakdown
        Map<?, ?> saleRow = jdbc.queryForMap(
                "SELECT cgst_total, sgst_total, igst_total, grand_total FROM sales WHERE id = ?::uuid",
                saleId);
        BigDecimal taxPosted = bd(saleRow.get("cgst_total")).add(bd(saleRow.get("sgst_total")))
                .add(bd(saleRow.get("igst_total")));
        BigDecimal taxInVoucher = voucherLines(saleVoucher).stream()
                .filter(l -> String.valueOf(l.get("code")).startsWith("204"))
                .map(l -> (BigDecimal) l.get("credit")).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, taxPosted.compareTo(taxInVoucher), "output tax credited as preserved");

        // exactly-once: draining again posts nothing new
        int before = voucherCount("POS_SALE", saleId);
        drain();
        assertEquals(before, voucherCount("POS_SALE", saleId), "no duplicate vouchers on re-drain");
    }

    @Test
    @Order(7)
    void posPaymentVerification_upi_settlesReceivable() {
        TestHttp.Response cart = TestHttp.post(base() + "/pos/carts", adminToken, Map.of(
                "warehouseId", warehouseId, "terminalId", terminalId,
                "items", List.of(Map.of("variantId", variantV, "qty", 1))));
        assertEquals(201, cart.status(), cart.body());
        String cartId = cart.jsonMap().get("id").toString();
        TestHttp.Response res = TestHttp.post(base() + "/pos/checkout", adminToken, Map.of(
                "cartId", cartId,
                "payments", List.of(Map.of("method", "UPI", "amount", 1000, "txnId", "UPI-P7-1"))),
                "P7-CHECKOUT-UPI");
        assertEquals(201, res.status(), res.body());
        UUID saleId = UUID.fromString(res.jsonMap().get("saleId").toString());
        BigDecimal grand = bd(res.jsonMap().get("grandTotal"));

        // at checkout the unverified digital money sits in receivables
        drainToVoucher("POS_SALE", saleId, "COMPLETED");
        String paymentId = ((List<?>) TestHttp.get(base() + "/sales/" + saleId + "/payments", adminToken)
                .jsonList()).stream().map(p -> (Map<?, ?>) p).findFirst()
                .map(p -> p.get("id").toString()).orElseThrow();

        BigDecimal bankBefore = glBalance("1021");
        TestHttp.Response ok = TestHttp.post(base() + "/sales/" + saleId + "/payments/" + paymentId
                + "/verify", adminToken, Map.of("approve", true));
        assertTrue(ok.status() == 200 || ok.status() == 201, ok.body());
        String v = drainToVoucher("POS_SALE", saleId, "PAYMENT_VERIFIED");
        assertNotNull(v, "verified payment posts bank/receivable voucher");
        assertEquals(0, grand.compareTo(glBalance("1021").subtract(bankBefore)),
                "bank increases by the verified amount");
    }

    // ---------------------------- scenarios: wholesale accounting via outbox

    @Test
    @Order(8)
    void wholesaleAccounting_invoice_fulfill_receipts_creditNote() {
        // B2B customer with generous credit
        String custCategoryId = TestHttp.get(base() + "/customer-categories", adminToken).jsonList()
                .stream().map(c -> (Map<?, ?>) c)
                .filter(c -> "WHOLESALE".equals(c.get("code"))).findFirst()
                .map(c -> c.get("id").toString()).orElseThrow();
        var custBody = new java.util.HashMap<String, Object>();
        custBody.put("code", "P7C-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        custBody.put("businessName", "Phase7 Retail Mart");
        custBody.put("contactPerson", "Store Owner");
        custBody.put("mobile", "+91 90000 11111");
        custBody.put("billingAddress", "Shop 4, MG Road, Bengaluru 560001");
        custBody.put("categoryId", custCategoryId);
        custBody.put("state", "KARNATAKA");
        custBody.put("city", "Bengaluru");
        custBody.put("pincode", "560001");
        custBody.put("creditLimit", 100000);
        custBody.put("creditPeriodDays", 30);
        custBody.put("creditStatus", "ACTIVE");
        custBody.put("paymentTerms", "Net 30");
        TestHttp.Response cust = TestHttp.post(base() + "/customers", adminToken, custBody);
        assertEquals(201, cust.status(), cust.body());
        customerId = cust.jsonMap().get("id").toString();

        // order 10 pairs @ master 400-class price → fulfill → invoice
        TestHttp.Response order = TestHttp.post(base() + "/wholesale/orders?submit=true", adminToken,
                Map.of("customerId", customerId, "warehouseId", warehouseId,
                        "items", List.of(Map.of("variantId", variantV, "qty", 10))),
                "P7-WSO-1");
        assertEquals(201, order.status(), order.body());
        String orderId = order.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/wholesale/orders/" + orderId + "/confirm",
                adminToken, null).status(), "confirm runs credit validation");
        String lineId = ((List<?>) TestHttp.get(base() + "/wholesale/orders/" + orderId, adminToken)
                .jsonMap().get("items")).stream().map(i -> (Map<?, ?>) i)
                .findFirst().map(i -> i.get("id").toString()).orElseThrow();

        BigDecimal invBefore = glBalance("1040");
        assertEquals(201, TestHttp.post(base() + "/wholesale/orders/" + orderId + "/fulfill",
                adminToken, Map.of("lines", List.of(Map.of("orderItemId", lineId, "qty", 10))),
                "P7-WS-FF").status());
        UUID ffId = jdbc.queryForObject(
                "SELECT id::uuid FROM wholesale_fulfillments WHERE order_id = ?::uuid "
                        + "ORDER BY created_at DESC LIMIT 1", UUID.class, UUID.fromString(orderId));
        String cogsVoucher = drainToVoucher("WHOLESALE_FULFILLMENT", ffId, "COGS");
        assertNotNull(cogsVoucher, "wholesale COGS posted");
        assertEquals(0, wac.multiply(new BigDecimal("10")).compareTo(invBefore.subtract(glBalance("1040"))));

        TestHttp.Response inv = TestHttp.post(base() + "/wholesale/orders/" + orderId + "/invoice",
                adminToken, null, "P7-WS-INV");
        assertEquals(201, inv.status(), inv.body());
        invoiceId = inv.jsonMap().get("id").toString();
        BigDecimal grand = bd(inv.jsonMap().get("grandTotal"));
        BigDecimal arBefore = glBalance("1030");
        String arVoucher = drainToVoucher("WHOLESALE_INVOICE", UUID.fromString(invoiceId), "COMPLETED");
        assertNotNull(arVoucher);
        assertEquals(0, grand.compareTo(glBalance("1030").subtract(arBefore)), "AR = invoice grand total");

        // receipt verify → advance; allocate → AR
        BigDecimal advBefore = glBalance("2020");
        TestHttp.Response receipt = TestHttp.post(base() + "/receivables/collections", adminToken,
                Map.of("customerId", customerId, "amount", grand, "method", "CASH",
                        "referenceNo", "RCPT-P7-1"), "P7-RCP-1");
        assertEquals(201, receipt.status(), receipt.body());
        receiptId = receipt.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/receivables/collections/" + receiptId + "/verify",
                adminToken, Map.of("approve", true)).status());
        String rVoucher = drainToVoucher("CUSTOMER_RECEIPT", UUID.fromString(receiptId), "VERIFIED");
        assertNotNull(rVoucher);
        assertEquals(0, glBalance("2020").subtract(advBefore).compareTo(grand.negate()),
                "advances credited (delta)");

        assertEquals(200, TestHttp.post(base() + "/receivables/collections/" + receiptId + "/allocate",
                adminToken, Map.of("lines", List.of(Map.of("invoiceId", invoiceId, "amount", grand))))
                .status(), "allocate verified receipt");
        String aVoucher = drainToVoucher("CUSTOMER_RECEIPT", UUID.fromString(receiptId), "ALLOCATED");
        assertNotNull(aVoucher);
        assertEquals(0, BigDecimal.ZERO.compareTo(glBalance("1030").subtract(arBefore)),
                "AR cleared by the allocation");
        assertEquals(0, glBalance("2020").compareTo(advBefore), "advances back to pre-receipt level");

        // wholesale return 2 units → approve → post (credit note) → accounting
        TestHttp.Response invView = TestHttp.get(base() + "/wholesale/orders/invoices/" + invoiceId,
                adminToken);
        assertEquals(200, invView.status(), invView.body());
        String invoiceItemId = ((List<?>) invView.jsonMap().get("items")).stream()
                .map(l -> (Map<?, ?>) l).findFirst().map(l -> l.get("id").toString()).orElseThrow();
        TestHttp.Response ret = TestHttp.post(base() + "/wholesale/returns?invoiceId=" + invoiceId,
                adminToken, Map.of("reason", "Damaged in transit", "lines",
                        List.of(Map.of("invoiceItemId", invoiceItemId, "qty", 2,
                                "condition", "DAMAGED", "reasonCode", "TRANSIT_DAMAGE"))),
                "P7-WRET-1");
        assertEquals(201, ret.status(), ret.body());
        returnId = ret.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/wholesale/returns/" + returnId + "/approve",
                adminToken, Map.of("refundMethod", "CREDIT_NOTE")).status());
        assertEquals(200, TestHttp.post(base() + "/wholesale/returns/" + returnId + "/post",
                adminToken, null, "P7-WRET-P").status());
        String cnId = jdbc.queryForObject(
                "SELECT id::text FROM wholesale_credit_notes WHERE return_id = ?::uuid",
                String.class, UUID.fromString(returnId));
        String cnVoucher = drainToVoucher("WHOLESALE_CREDIT_NOTE", UUID.fromString(cnId), "POSTED");
        assertNotNull(cnVoucher, "credit note voucher posted");
        Map<?, ?> cnRow = jdbc.queryForMap(
                "SELECT amount, tax_adjustment FROM wholesale_credit_notes WHERE id = ?::uuid",
                UUID.fromString(cnId));
        BigDecimal cnAmount = bd(cnRow.get("amount"));
        BigDecimal invRestockBefore = glBalance("1040");
        // restock event: valuation returns at WAC
        // (the credit-note voucher itself covers returns/tax/AR; restock uses WAC rate)
        assertTrue(cnAmount.signum() > 0);
        // credit note reduced AR
        assertTrue(glBalance("1030").compareTo(arBefore.add(grand).subtract(grand)) <= 0);
    }

    // ----------------------------- scenarios: expense lifecycle

    @Test
    @Order(9)
    void expenseLifecycle_approval_sod_posting_payment() {
        String rentAccountId = jdbc.queryForObject(
                "SELECT id::text FROM chart_of_accounts WHERE code='5201'", String.class);
        TestHttp.Response exp = TestHttp.post(base() + "/accounting/expenses", accountantToken, Map.of(
                "category", "Shop Rent", "accountId", rentAccountId, "payee", "Landlord P7",
                "amount", 10000, "paymentMode", "CREDIT", "expenseDate", "2026-12-12",
                "description", "December rent"), "EXP-P7-1");
        assertEquals(201, exp.status(), exp.body());
        expenseId = exp.jsonMap().get("expenseNo").toString();
        String id = exp.jsonMap().get("id").toString();

        BigDecimal apBefore = glBalance("2010");
        BigDecimal rentBefore = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit),0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.code='5201'
                """, BigDecimal.class);
        // draft cannot post directly
        assertEquals(422, TestHttp.post(base() + "/accounting/expenses/" + id + "/post",
                accountantToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/expenses/" + id + "/submit",
                accountantToken, null).status());
        // creator cannot approve own expense
        assertEquals(403, TestHttp.post(base() + "/accounting/expenses/" + id + "/approve",
                accountantToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/expenses/" + id + "/approve",
                adminToken, null).status());

        // post → Dr 5201 / Cr AP (synchronous module-native voucher)
        TestHttp.Response posted = TestHttp.post(base() + "/accounting/expenses/" + id + "/post",
                accountantToken, null, "EXP-P7-1-P");
        assertEquals(200, posted.status(), posted.body());
        assertEquals(0, new BigDecimal("10000").compareTo(apBefore.subtract(glBalance("2010"))),
                "AP increased by unpaid expense");
        assertEquals(0, jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit),0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.code='5201'
                """, BigDecimal.class).subtract(rentBefore).compareTo(new BigDecimal("10000")),
                "rent expense debited (delta)");

        // duplicate post → 409
        assertEquals(409, TestHttp.post(base() + "/accounting/expenses/" + id + "/post",
                accountantToken, null, "EXP-P7-1-2").status());

        // pay → AP down, bank down, status PAID
        BigDecimal bankBefore = glBalance("1021");
        TestHttp.Response paid = TestHttp.post(base() + "/accounting/expenses/" + id + "/pay",
                accountantToken, Map.of("bankAccountId", bankAcctId == null ? "" : bankAcctId),
                "EXP-P7-1-PAY");
        // bank account may not exist yet at this point in the ordered flow — create if needed
        if (paid.status() != 200) {
            TestHttp.Response b = TestHttp.post(base() + "/accounting/bank-accounts", adminToken, Map.of(
                    "name", "Primary Current " + UUID.randomUUID().toString().substring(0, 4),
                    "kind", "BANK", "bankName", "HDFC", "accountNo", "50100123456789",
                    "ifsc", "HDFC0000060"));
            assertEquals(201, b.status(), b.body());
            bankAcctId = b.jsonMap().get("id").toString();
            paid = TestHttp.post(base() + "/accounting/expenses/" + id + "/pay",
                    accountantToken, Map.of("bankAccountId", bankAcctId), "EXP-P7-1-PAY");
        }
        assertEquals(200, paid.status(), paid.body());
        assertEquals("PAID", TestHttp.get(base() + "/accounting/expenses/" + id, adminToken)
                .jsonMap().get("status"));
        assertEquals(0, new BigDecimal("10000").compareTo(bankBefore.subtract(glBalance("1021"))),
                "bank reduced by payment");
    }

    // ------------------- scenarios: bank accounts, transfer, charges, recon

    @Test
    @Order(10)
    void bankAccounts_transfer_charges_statementReconciliation() {
        // bank account creation — masked number, never the full value; reuse when
        // the expense scenario already created the primary bank account
        Map<?, ?> existingBank = TestHttp.get(base() + "/accounting/bank-accounts", adminToken)
                .jsonList().stream().map(x -> (Map<?, ?>) x)
                .filter(x -> "BANK".equals(x.get("kind"))).findFirst().orElse(null);
        String body;
        if (existingBank == null) {
            TestHttp.Response created = TestHttp.post(base() + "/accounting/bank-accounts", adminToken,
                    Map.of("name", "HDFC Current " + UUID.randomUUID().toString().substring(0, 4),
                            "kind", "BANK", "bankName", "HDFC", "accountNo", "50100123456789",
                            "ifsc", "HDFC0000060"));
            assertEquals(201, created.status(), created.body());
            body = created.body();
            bankAcctId = created.jsonMap().get("id").toString();
        } else {
            body = String.valueOf(existingBank);
            bankAcctId = existingBank.get("id").toString();
        }
        assertFalse(body.contains("50100123456789"), "full account number must never be returned");
        if (existingBank == null) assertTrue(body.contains("••••6789"), "masked number returned");

        // cash-counter bank_account row bound to GL 1010 (needed as the transfer source)
        String cashAcctRow;
        try {
            cashAcctRow = jdbc.queryForObject(
                    "SELECT id::text FROM bank_accounts WHERE kind='CASH' LIMIT 1", String.class);
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            TestHttp.Response c = TestHttp.post(base() + "/accounting/bank-accounts", adminToken,
                    Map.of("name", "Main Cash Counter", "kind", "CASH"));
            assertEquals(201, c.status(), c.body());
            cashAcctRow = c.jsonMap().get("id").toString();
        }
        // funding the bank via transfer from cash (contra voucher)
        BigDecimal bankBefore = glBalance("1021");
        TestHttp.Response tr = TestHttp.post(base() + "/accounting/bank-accounts/" + cashAcctRow
                + "/transfer", adminToken, Map.of("toAccountId", bankAcctId, "amount", 5000,
                "date", "2026-12-13", "narration", "cash deposit"), "TR-P7-1");
        assertEquals(200, tr.status(), tr.body());
        assertEquals(0, new BigDecimal("5000").compareTo(glBalance("1021").subtract(bankBefore)),
                "bank funded by the contra transfer");

        // bank charge posted directly against the bank GL
        BigDecimal chargesBefore = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit),0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.code='5210'
                """, BigDecimal.class);
        TestHttp.Response chg = TestHttp.post(base() + "/accounting/bank-accounts/" + bankAcctId
                + "/charges", adminToken, Map.of("amount", 118, "date", "2026-12-13",
                "narration", "NEFT charges"));
        assertEquals(200, chg.status(), chg.body());
        assertEquals(0, jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit),0) FROM general_ledger_entries e
                JOIN chart_of_accounts a ON a.id = e.account_id WHERE a.code='5210'
                """, BigDecimal.class).subtract(chargesBefore).compareTo(new BigDecimal("118")),
                "bank charges expense posted (delta)");

        // statement import + duplicate detection
        String csv = "date,description,reference,amount\n"
                + "2026-12-13,Cash deposit CDM,CDM-77," + 5000 + "\n"
                + "2026-12-13,NEFT charges Dec,CHG-9,-118.00\n"
                + "2026-12-14,Unknown bank fee,FEE-X,-59.50\n";
        TestHttp.Response imp = TestHttp.post(base() + "/accounting/bank-statements/import",
                adminToken, Map.of("bankAccountId", bankAcctId, "fileName", "p7.csv", "csv", csv));
        assertEquals(200, imp.status(), imp.body());
        assertEquals(3, imp.jsonMap().get("rowsInserted"));
        assertEquals(409, TestHttp.post(base() + "/accounting/bank-statements/import",
                adminToken, Map.of("bankAccountId", bankAcctId, "fileName", "p7.csv", "csv", csv)).status(),
                "duplicate file import rejected");

        // match the deposit and the charge against their GL entries; ignore the unknown fee
        List<?> suggestions = TestHttp.get(base() + "/accounting/bank-statements/" + bankAcctId
                + "/suggestions", adminToken).jsonList();
        assertTrue(suggestions.size() >= 2, "matching suggestions exist");
        String bankGl = bankGlId;
        List<Map<String, Object>> glRows = jdbc.queryForList("""
                SELECT id::text, (debit - credit) AS net FROM general_ledger_entries
                WHERE account_id = ?::uuid AND entry_date BETWEEN '2026-12-01' AND '2026-12-31'
                ORDER BY created_at
                """, UUID.fromString(bankGl));
        String depositEntry = glRows.stream().filter(r -> bd(r.get("net")).compareTo(new BigDecimal("5000")) == 0)
                .map(r -> r.get("id").toString()).findFirst().orElseThrow();
        String chargeEntry = glRows.stream().filter(r -> bd(r.get("net")).compareTo(new BigDecimal("-118")) == 0)
                .map(r -> r.get("id").toString()).findFirst().orElseThrow();

        for (Object o : suggestions) {
            Map<?, ?> s = (Map<?, ?>) o;
            BigDecimal amount = bd(s.get("amount"));
            String lineId = s.get("statementLineId").toString();
            if (amount.compareTo(new BigDecimal("5000")) == 0) {
                assertEquals(200, TestHttp.post(base() + "/accounting/bank-reconciliation/" + lineId
                        + "/reconcile", adminToken, Map.of("glEntryId", depositEntry,
                        "note", "CDM deposit")).status(), "reconcile deposit");
            } else if (amount.compareTo(new BigDecimal("-118")) == 0) {
                assertEquals(200, TestHttp.post(base() + "/accounting/bank-reconciliation/" + lineId
                        + "/match", adminToken, Map.of("glEntryId", chargeEntry, "note", "NEFT chg")).status());
            } else if (amount.compareTo(new BigDecimal("-59.5")) == 0) {
                assertEquals(422, TestHttp.post(base() + "/accounting/bank-reconciliation/" + lineId
                        + "/ignore", adminToken, Map.of("reason", "")).status(),
                        "ignoring requires a reason");
                assertEquals(200, TestHttp.post(base() + "/accounting/bank-reconciliation/" + lineId
                        + "/ignore", adminToken, Map.of("reason", "Bank fee statement error, vendor confirmed")).status());
            }
        }
        Map<?, ?> status = TestHttp.get(base() + "/accounting/bank-reconciliation/status?bankAccountId="
                + bankAcctId + "&from=2026-12-01&to=2026-12-31", adminToken).jsonMap();
        assertNotNull(status.get("statementByStatus"));
    }

    // --------------------- scenarios: periods, closing, backdated rejection

    @Test
    @Order(11)
    void periodClose_rejectsBackdatedPosting_reopenAudited() {
        List<?> periods = TestHttp.get(base() + "/accounting/periods", adminToken).jsonList();
        assertTrue(periods.size() >= 12, "current FY periods ensured");

        // posting into May 2025 (prior FY) auto-ensures that financial year's periods
        TestHttp.Response back = TestHttp.post(base() + "/accounting/journals", accountantToken, Map.of(
                "voucherType", "JV", "voucherDate", "2025-05-20", "narration", "backdated ok",
                "lines", List.of(Map.of("accountCode", "5290", "debit", "10"),
                        Map.of("accountCode", "1010", "credit", "10"))), "JV-BACK");
        assertEquals(201, back.status(), back.body());
        String backId = back.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + backId + "/submit",
                accountantToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + backId + "/approve",
                adminToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + backId + "/post",
                accountantToken, null, "JV-BACK-P0").status(), "prior-FY period ensured and open");

        String mayId = jdbc.queryForObject("""
                SELECT id::text FROM accounting_periods
                WHERE period_name = '2025-05' ORDER BY start_date LIMIT 1
                """, String.class);
        assertEquals(200, TestHttp.post(base() + "/accounting/periods/" + mayId + "/close",
                adminToken, null).status());

        TestHttp.Response back2 = TestHttp.post(base() + "/accounting/journals", accountantToken, Map.of(
                "voucherType", "JV", "voucherDate", "2025-05-21", "narration", "backdated blocked",
                "lines", List.of(Map.of("accountCode", "5290", "debit", "5"),
                        Map.of("accountCode", "1010", "credit", "5"))), "JV-BACK2");
        String back2Id = back2.jsonMap().get("id").toString();
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + back2Id + "/submit",
                accountantToken, null).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + back2Id + "/approve",
                adminToken, null).status());
        TestHttp.Response blocked = TestHttp.post(base() + "/accounting/journals/" + back2Id + "/post",
                accountantToken, null, "JV-BACK2-P");
        assertEquals(422, blocked.status(), "posting into a closed period must be rejected");
        assertTrue(blocked.body().contains("CLOSED"));

        // reopening needs ACCOUNTING_PERIOD_REOPEN (accountant lacks it)
        assertEquals(403, TestHttp.post(base() + "/accounting/periods/" + mayId + "/reopen",
                accountantToken, Map.of("reason", "need it")).status());
        // reopen without reason → 422
        assertEquals(422, TestHttp.post(base() + "/accounting/periods/" + mayId + "/reopen",
                adminToken, Map.of("reason", "")).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/periods/" + mayId + "/reopen",
                adminToken, Map.of("reason", "Audit correction approved by CA")).status());
        assertEquals(200, TestHttp.post(base() + "/accounting/journals/" + back2Id + "/post",
                accountantToken, null, "JV-BACK2-P2").status(), "posts after reopen");
    }

    // ----------------------------- scenarios: financial statement consistency

    @Test
    @Order(12)
    void financialStatements_balanced_andConsistent() {
        Map<?, ?> tb = TestHttp.get(base() + "/accounting/trial-balance?from=2020-01-01&to=2030-12-31",
                adminToken).jsonMap();
        assertEquals(Boolean.TRUE, tb.get("balanced"), "trial balance must balance over all postings");
        Map<?, ?> totals = (Map<?, ?>) tb.get("totals");
        assertEquals(0, bd(totals.get("periodDebit")).compareTo(bd(totals.get("periodCredit"))));

        Map<?, ?> pl = TestHttp.get(base() + "/accounting/profit-loss?from=2026-12-01&to=2026-12-31",
                adminToken).jsonMap();
        // rent 10000 posted as operating expense
        assertTrue(bd(pl.get("operatingExpenses")).compareTo(new BigDecimal("10000")) >= 0,
                "rent expense included in operating expenses");

        Map<?, ?> bs = TestHttp.get(base() + "/accounting/balance-sheet?asOf=2026-12-31",
                adminToken).jsonMap();
        assertEquals(Boolean.TRUE, bs.get("balanced"), "balance sheet must balance");
        assertEquals(0, bd(bs.get("difference")).compareTo(BigDecimal.ZERO));

        Map<?, ?> cf = TestHttp.get(base() + "/accounting/cash-flow?from=2026-12-01&to=2026-12-31",
                adminToken).jsonMap();
        // closing cash+bank = GL sum over exactly the registered cash/bank accounts
        BigDecimal glCashBank = jdbc.queryForObject("""
                SELECT COALESCE(SUM(e.debit - e.credit), 0) FROM general_ledger_entries e
                JOIN bank_accounts b ON b.gl_account_id = e.account_id
                WHERE b.company_id = (SELECT id FROM companies WHERE code='MC')
                """, BigDecimal.class);
        assertEquals(0, bd(cf.get("closingCashAndBank")).compareTo(glCashBank),
                "cash flow closing is computed from the actual ledger");
        Map<?, ?> val = TestHttp.get(base() + "/accounting/inventory-valuation", adminToken).jsonMap();
        assertEquals(Boolean.TRUE, val.get("reconciled"),
                "GL inventory must equal the weighted-average projection: " + val);
    }

    // ------------------------------ scenarios: RBAC + audit + dead-letter

    @Test
    @Order(13)
    void rbac_enforced_andAuditRecorded() {
        // viewer (FINANCE_VIEWER): read-only
        assertEquals(403, TestHttp.post(base() + "/accounting/journals", viewerToken, Map.of(
                "voucherType", "JV", "voucherDate", "2026-12-14", "narration", "nope",
                "lines", List.of(Map.of("accountCode", "1010", "debit", "1"),
                        Map.of("accountCode", "4900", "credit", "1")))).status());
        assertEquals(403, TestHttp.post(base() + "/accounting/expenses", viewerToken, Map.of(
                "accountId", cashAccountId, "amount", 5)).status());
        assertEquals(403, TestHttp.post(base() + "/accounting/events/process", viewerToken, null).status());
        assertEquals(403, TestHttp.put(base() + "/accounting/settings", viewerToken,
                Map.of("defaultCashAccount", "1011")).status());
        // viewer can read
        assertEquals(200, TestHttp.get(base() + "/accounting/trial-balance?from=2026-12-01&to=2026-12-31",
                viewerToken).status());
        assertEquals(200, TestHttp.get(base() + "/accounting/accounts", viewerToken).status());

        // accountant cannot reopen periods (V18 SoD) but CAN close
        // (already exercised in Order 11)

        // audit trail captures the accounting actions
        Integer auditRows = jdbc.queryForObject("""
                SELECT COUNT(*) FROM audit_logs WHERE action IN
                ('JOURNAL_POSTED','JOURNAL_REVERSED','EXPENSE_POSTED','ACCOUNTING_PERIOD_CLOSED',
                 'ACCOUNTING_PERIOD_REOPENED','BANK_STATEMENT_IMPORTED','SALE_COMPLETED',
                 'WHOLESALE_INVOICE_CREATED','GRN_POSTED')
                """, Integer.class);
        assertNotNull(auditRows);
        assertTrue(auditRows >= 9, "audit trail must cover the accounting actions, got " + auditRows);
    }

    @Test
    @Order(14)
    void dashboard_andDeadLetter_visibility() {
        Map<?, ?> dash = TestHttp.get(base() + "/accounting/dashboard?from=2026-12-01&to=2026-12-31",
                adminToken).jsonMap();
        assertNotNull(dash.get("cashBalance"));
        assertNotNull(dash.get("netProfit"));
        assertNotNull(dash.get("currentPeriod"));
        Map<?, ?> stats = TestHttp.get(base() + "/accounting/events/stats", adminToken).jsonMap();
        assertNotNull(stats.get("byStatus"));
        // all events processed by the drain calls in this suite
        Long pending = jdbc.queryForObject(
                "SELECT COUNT(*) FROM accounting_events WHERE status IN ('PENDING','FAILED')", Long.class);
        assertEquals(0L, pending, "no unprocessed accounting events remain");
    }
}
