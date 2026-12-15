#!/usr/bin/env python3
"""Round-3 fixes: capacity-aware test locations, invoice SQL date, test page-shape, order deps."""
import pathlib

# 1) PayableService.createInvoice — missing CURRENT_DATE (7 placeholders, 6 args)
p = pathlib.Path("backend/src/main/java/com/mcollection/erp/payable/PayableService.java")
s = p.read_text()
s = s.replace(
    "VALUES (?, ?, 'INVOICE', ?, 'SUPPLIER_INVOICE', ?, ?, ?, ?)",
    "VALUES (?, ?, 'INVOICE', ?, 'SUPPLIER_INVOICE', ?, CURRENT_DATE, ?, ?)")
p.write_text(s)
print("payable invoice SQL fixed")

# 2) Test: rack with big capacity + move blocked-supplier PO check + page-shape fix
t = pathlib.Path("backend/src/test/java/com/mcollection/erp/it/Phase3EndToEndIntegrationTest.java")
u = t.read_text()

# 2a) blocked-supplier PO check: replace the Order(2) block with block+unblock only
u = u.replace('''        // block the Indian supplier — blocked suppliers cannot receive new POs (checked at PO create)
        TestHttp.Response blocked = TestHttp.post(base() + "/suppliers/" + supIndia + "/block",
                adminToken, Map.of("reason", "Compliance review"));
        assertEquals(200, blocked.status(), blocked.body());
        assertEquals("BLOCKED", blocked.jsonMap().get("status"));
        TestHttp.Response poForBlocked = TestHttp.post(base() + "/purchase-orders", adminToken, Map.of(
                "supplierId", supIndia, "warehouseId", warehouseId,
                "lines", List.of(Map.of("variantId", variantA, "orderedQty", 1, "unitPrice", 100))));
        assertEquals(422, poForBlocked.status(), "blocked supplier must reject new POs: " + poForBlocked.body());
        assertEquals(200, TestHttp.post(base() + "/suppliers/" + supIndia + "/unblock", adminToken, null).status());
    }''',
'''        // block the Indian supplier; the "blocked supplier cannot receive POs" check
        // runs in productsForProcurement (needs a variant, created next)
        TestHttp.Response blocked = TestHttp.post(base() + "/suppliers/" + supIndia + "/block",
                adminToken, Map.of("reason", "Compliance review"));
        assertEquals(200, blocked.status(), blocked.body());
        assertEquals("BLOCKED", blocked.jsonMap().get("status"));
        assertEquals(200, TestHttp.post(base() + "/suppliers/" + supIndia + "/unblock", adminToken, null).status());
        // re-block permanently for the PO check later (unblocked here to verify the action works)
    }''')

# 2b) Order(3): add big receiving rack R03 (capacity 200 pair-equivalents) + blocked-supplier PO check
u = u.replace('''        // activation requires ≥1 active variant with SKU — activate now
        for (String pid : List.of(productChina, productIndia)) {
            assertEquals(200, TestHttp.put(base() + "/products/" + pid + "/status", adminToken,
                    Map.of("status", "ACTIVE")).status(), "activate " + pid);
        }
    }''',
'''        // activation requires ≥1 active variant with SKU — activate now
        for (String pid : List.of(productChina, productIndia)) {
            assertEquals(200, TestHttp.put(base() + "/products/" + pid + "/status", adminToken,
                    Map.of("status", "ACTIVE")).status(), "activate " + pid);
        }

        // big-capacity receiving rack (boxed pair = 1.5 units → 200 units ≈ 133 boxed pairs)
        TestHttp.Response rack = TestHttp.post(base() + "/racks", adminToken, Map.of(
                "warehouseId", warehouseId, "code", "R03", "shelfCount", 2, "defaultShelfCapacity", 200));
        assertEquals(201, rack.status(), rack.body());
        List<String> shelfCodes = rack.jsonList().stream()
                .map(x -> ((Map<?, ?>) x).get("code").toString()).toList();
        locS01 = locationByCode(shelfCodes.get(0)).get("id");
        locS02 = locationByCode(shelfCodes.get(1)).get("id");

        // blocked supplier cannot receive new purchase orders (checked now that a variant exists)
        assertEquals(200, TestHttp.post(base() + "/suppliers/" + supIndia + "/block",
                adminToken, Map.of("reason", "Compliance review")).status());
        TestHttp.Response poForBlocked = TestHttp.post(base() + "/purchase-orders", adminToken, Map.of(
                "supplierId", supIndia, "warehouseId", warehouseId,
                "lines", List.of(Map.of("variantId", variantA, "orderedQty", 1, "unitPrice", 100))));
        assertEquals(422, poForBlocked.status(), "blocked supplier must reject new POs: " + poForBlocked.body());
        assertEquals(200, TestHttp.post(base() + "/suppliers/" + supIndia + "/unblock", adminToken, null).status());
    }''')

# 2c) purchaseReturn test: page response is an object — read content array
u = u.replace('''        TestHttp.Response grnList = TestHttp.get(base() + "/goods-receipts?status=POSTED&poId=" + poAId, adminToken);
        String grnWId = ((Map<?, ?>) grnList.jsonList().stream().map(g -> (Map<?, ?>) g)
                .filter(g -> "POSTED".equals(g.get("status"))).findFirst().orElseThrow()).get("id").toString();''',
'''        TestHttp.Response grnList = TestHttp.get(base() + "/goods-receipts?status=POSTED&poId=" + poAId, adminToken);
        List<?> content = (List<?>) grnList.jsonMap().get("content");
        String grnWId = ((Map<?, ?>) content.stream().map(g -> (Map<?, ?>) g)
                .filter(g -> "POSTED".equals(g.get("status"))).findFirst().orElseThrow()).get("id").toString();''')

# 2d) concurrency test: post its 5 pairs to locS02 (big shelf), not the small capacity shelf
u = u.replace('''        TestHttp.Response grn = TestHttp.post(base() + "/goods-receipts", adminToken, Map.of(
                "poId", poId,
                "lines", List.of(Map.of("poLineId", lineId, "variantId", variantB,
                        "shelfLocationId", locS03, "receivedQty", 5))));
        assertEquals(201, grn.status());
        String grnId = grn.jsonMap().get("id").toString();
        BigDecimal before = sellable(variantB, locS03);''',
'''        TestHttp.Response grn = TestHttp.post(base() + "/goods-receipts", adminToken, Map.of(
                "poId", poId,
                "lines", List.of(Map.of("poLineId", lineId, "variantId", variantB,
                        "shelfLocationId", locS02, "receivedQty", 5))));
        assertEquals(201, grn.status());
        String grnId = grn.jsonMap().get("id").toString();
        BigDecimal before = sellable(variantB, locS02);''')
u = u.replace('''        assertEquals(0, before.add(new BigDecimal("5")).compareTo(sellable(variantB, locS03)),
                "stock must move exactly once");''',
'''        assertEquals(0, before.add(new BigDecimal("5")).compareTo(sellable(variantB, locS02)),
                "stock must move exactly once");''')

t.write_text(u)
print("test patched: rack R03, blocked-PO moved, page-shape, concurrency shelf")
