#!/usr/bin/env python3
"""Fix V8 missing created_at columns (BaseEntity maps them), supplier flush, test bd() helper."""
import pathlib, re

# 1) V8: add created_at to tables whose entities extend BaseEntity
v8 = pathlib.Path("backend/src/main/resources/db/migration/V8__phase3_procurement.sql")
s = v8.read_text()
fixes = [
    # purchase_order_approvals: add created_at before the index
    ("""    actor_name varchar(120),
    acted_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_po_approvals_po ON purchase_order_approvals (po_id, acted_at);""",
     """    actor_name varchar(120),
    acted_at  timestamptz NOT NULL DEFAULT now(),
    created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_po_approvals_po ON purchase_order_approvals (po_id, acted_at);"""),
    ("""    quarantine_location_id uuid REFERENCES warehouse_locations(id),
    notes                varchar(500)
);
CREATE INDEX idx_grn_inspections_line ON goods_receipt_inspections (grn_line_id, inspected_at);""",
     """    quarantine_location_id uuid REFERENCES warehouse_locations(id),
    notes                varchar(500),
    created_at           timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_grn_inspections_line ON goods_receipt_inspections (grn_line_id, inspected_at);"""),
    ("""    created_by   uuid NOT NULL REFERENCES users(id),
    posted_at    timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_val_adj_variant ON inventory_valuation_adjustments (variant_id, posted_at DESC);""",
     """    created_by   uuid NOT NULL REFERENCES users(id),
    posted_at    timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_val_adj_variant ON inventory_valuation_adjustments (variant_id, posted_at DESC);"""),
    ("""    status       varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','EXHAUSTED','REVERSED')),
    received_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_layers_variant ON inventory_cost_layers (variant_id, received_at DESC);""",
     """    status       varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','EXHAUSTED','REVERSED')),
    received_at  timestamptz NOT NULL DEFAULT now(),
    created_at   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_layers_variant ON inventory_cost_layers (variant_id, received_at DESC);"""),
    ("""    qty_returned numeric(14,2) NOT NULL DEFAULT 0 CHECK (qty_returned >= 0),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_variant_origin UNIQUE (variant_id, origin)
);""",
     """    qty_returned numeric(14,2) NOT NULL DEFAULT 0 CHECK (qty_returned >= 0),
    created_at   timestamptz NOT NULL DEFAULT now(),
    updated_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_variant_origin UNIQUE (variant_id, origin)
);"""),
    ("""    actor_id    uuid REFERENCES users(id),
    occurred_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_history_variant ON variant_cost_history (variant_id, occurred_at DESC);""",
     """    actor_id    uuid REFERENCES users(id),
    occurred_at timestamptz NOT NULL DEFAULT now(),
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_history_variant ON variant_cost_history (variant_id, occurred_at DESC);"""),
]
for old, new in fixes:
    if old not in s:
        print("V8 anchor missing:", old[:60].replace("\n", "\\n"))
    else:
        s = s.replace(old, new, 1)
v8.write_text(s)
print("V8 patched")

# 2) SupplierService: saveAndFlush before native FK insert
sup = pathlib.Path("backend/src/main/java/com/mcollection/erp/supplier/SupplierService.java")
t = sup.read_text()
t = t.replace("        s = suppliers.save(s);\n        if (req.openingBalance()",
              "        s = suppliers.saveAndFlush(s); // flush: the opening-balance txn has an FK to this row\n        if (req.openingBalance()")
sup.write_text(t)
print("supplier flushed")

# 3) Test: bd() helper + replace JSON BigDecimal casts
test = pathlib.Path("backend/src/test/java/com/mcollection/erp/it/Phase3EndToEndIntegrationTest.java")
u = test.read_text()
u = u.replace("""    private Map<String, Object> costOf(String variantId) {""",
"""    /** JSON integers arrive as Integer — normalize every numeric JSON field through this. */
    private static BigDecimal bd(Object v) {
        return v instanceof BigDecimal b ? b : new BigDecimal(String.valueOf(v));
    }

    private Map<String, Object> costOf(String variantId) {""")
pairs = [
    ('(BigDecimal) po.jsonMap().get("grandTotal")', 'bd(po.jsonMap().get("grandTotal"))'),
    ('(BigDecimal) sl.get("remainingQty")', 'bd(sl.get("remainingQty"))'),
    ('(BigDecimal) poAfter.jsonMap().get("totalReceivedQty")', 'bd(poAfter.jsonMap().get("totalReceivedQty"))'),
    ('(BigDecimal) cost.get("qtyOnHand")', 'bd(cost.get("qtyOnHand"))'),
    ('(BigDecimal) cost.get("avgCost")', 'bd(cost.get("avgCost"))'),
    ('(BigDecimal) cost.get("totalValue")', 'bd(cost.get("totalValue"))'),
    ('(BigDecimal) after.get("qtyOnHand")', 'bd(after.get("qtyOnHand"))'),
    ('(BigDecimal) after.get("avgCost")', 'bd(after.get("avgCost"))'),
    ('(BigDecimal) before.get("avgCost")', 'bd(before.get("avgCost"))'),
    ('(BigDecimal) before.get("qtyOnHand")', 'bd(before.get("qtyOnHand"))'),
    ('(BigDecimal) ((Map<?, ?>) allocations.get(0)).get("allocatedAmount")',
     'bd(((Map<?, ?>) allocations.get(0)).get("allocatedAmount"))'),
    ('(BigDecimal) posted.jsonMap().get("totalQty")', 'bd(posted.jsonMap().get("totalQty"))'),
    ('(BigDecimal) posted.jsonMap().get("totalValue")', 'bd(posted.jsonMap().get("totalValue"))'),
    ('(BigDecimal) cn.get("amount")', 'bd(cn.get("amount"))'),
    ('(BigDecimal) inv.jsonMap().get("remaining")', 'bd(inv.jsonMap().get("remaining"))'),
    ('(BigDecimal) out.jsonMap().get("outstanding")', 'bd(out.jsonMap().get("outstanding"))'),
]
for old, new in pairs:
    u = u.replace(old, new)
test.write_text(u)
print("test bd() applied:", sum(1 for _, n in pairs if n in u), "of", len(pairs))
