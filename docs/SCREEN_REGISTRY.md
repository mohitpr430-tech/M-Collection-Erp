# SCREEN REGISTRY — Phase 1

Stable screen IDs. Reference images: `upload/06a66372-…png` (M Collection mockup — PRIMARY), `upload/l_4_….jpg` (generic ERP dashboard — SECONDARY layout reference).

| ID | Screen | Status | Route | Permissions (server-enforced) | Reference mapping & notes |
| --- | --- | --- | --- | --- | --- |
| AUTH-001 | Login | ✅ Implemented | `/login` | public | Mockup sidebar/logo language adopted; remember-me; no-fabrication |
| AUTH-002 | Forgot / Reset Password | ✅ Implemented | `/forgot-password`, `/reset-password` | public | Identical responses (no enumeration); token consumed once |
| CORE-001 | Business Dashboard | ✅ Implemented | `/` | `DASHBOARD_VIEW` | Mockup KPI-row layout; **real data only** — catalog counts; sales/stock KPIs render a professional "activates in Phase 2/3" panel instead of fabricated numbers |
| CORE-002 | Global Search | ✅ Minimal (Phase 1 scope) | topbar → `/products?q=` | `PRODUCT_VIEW` | Searches products by name/code/article; full entity-wide search deferred |
| CORE-003 | Notifications | ✅ Honest empty state | bell drawer | authenticated | States that alert sources arrive with Phase 2 (inventory); links to audit log for activity |
| CORE-004 | User Profile | ✅ Implemented | `/profile` | self | Also the must-change-password landing (AUTH bootstrap) |
| CORE-005 | Company Settings | ✅ Implemented | `/settings/company` | `COMPANY_VIEW` / `COMPANY_UPDATE` | M Collection defaults (INR, IST, FY April); GST disabled by design |
| USER-001 | User Listing | ✅ Implemented | `/users` | `USER_VIEW` | Search/filter, activate/deactivate with session revocation |
| USER-002 | Create/Edit User | ✅ Implemented | `/users/new`, `/users/:id/edit` | `USER_CREATE` / `USER_UPDATE` (+`USER_PASSWORD_RESET` for admin reset) | Role assignment, must-change-password |
| USER-003 | Role Management | ✅ Implemented | `/roles` (Roles tab) | `ROLE_VIEW` / `ROLE_CREATE` / `ROLE_UPDATE` | System roles protected |
| USER-004 | Permission Matrix | ✅ Implemented | `/roles` (Matrix tab) | `ROLE_VIEW` | Role × permission grid from live data |
| USER-005 | User Activity/Audit | ✅ Implemented | `/audit` | `AUDIT_VIEW` | Filterable immutable trail |
| PROD-001 | Product Listing | ✅ Implemented | `/products` | `PRODUCT_VIEW` | Mockup grid/filters; table view with SKU/price/status |
| PROD-002 | Add Product | ✅ Implemented | `/products/new` | `PRODUCT_CREATE` | Dynamic attributes render from category bindings |
| PROD-003 | Product Details | ✅ Implemented | `/products/:id` | `PRODUCT_VIEW` | Mockup drawer language; tabs: variants / images / history |
| PROD-004 | Edit Product | ✅ Implemented | `/products/:id/edit` | `PRODUCT_UPDATE` | Optimistic locking; 409 on concurrent edit |
| PROD-005 | Category Management | ✅ Implemented | `/categories` | `CATEGORY_*` | Tree with archive/restore; children-inherit attributes |
| PROD-006 | Brand Management | ✅ Implemented | `/brands` | `BRAND_*` | Duplicate (case-insensitive) rejection |
| PROD-007 | Dynamic Attributes | ✅ Implemented | `/attributes` | `ATTRIBUTE_*`, `ATTRIBUTE_BIND` | Definitions, options, category binding (required/order) |
| PROD-008 | Variant & Size Matrix | ✅ Implemented (single-add + API matrix) | product detail → Variants | `VARIANT_CREATE` | Matrix preview/create endpoint exists (`POST /products/{id}/variants/matrix`); UI uses single-add + list in Phase 1, full grid editor recommended for UAT feedback |
| PROD-009 | SKU Generator | ✅ Implemented | product detail → variant action | `SKU_GENERATE` | Template-driven; regeneration requires force; conflict on dup |
| PROD-010 | Barcode & QR Preview | ✅ Implemented | product detail → variant action | `BARCODE_VIEW` / `BARCODE_GENERATE` | PNG preview modal (Code128/QR), history; public lookup card mirrors mockup |
| PROD-011 | Product Image Gallery | ✅ Implemented | product detail → Images | `MEDIA_UPLOAD` / `MEDIA_DELETE` | Main image, ordering data, secure raw streaming |
| PROD-012 | Bulk Import/Export | ✅ Implemented | `/import-export` | `PRODUCT_IMPORT` / `PRODUCT_EXPORT` / `IMPORT_JOB_VIEW` | Template, preview-before-commit, row errors, history |
| PROD-013 | Product Change History | ✅ Implemented | product detail → History | `PRODUCT_HISTORY_VIEW` | Audit-derived, correlation IDs |

**Test scenarios per screen** are exercised at API level in `Phase1EndToEndIntegrationTest` (auth flows, RBAC denials, duplicates, activation gating, SKU concurrency, lookup safety, import commit, audit immutability, deactivation) and via Vitest for shared components. Manual UAT: `docs/UAT_CHECKLIST.md`.

**Deferred intentionally (Phase 2+):** POS billing, warehouse/rack views, live stock panels, e-commerce/marketplace screens — mockup serves as the visual reference.

---

# SCREEN REGISTRY — Phase 2 (Warehouse, Inventory & Barcode)

| ID | Screen | Status | Route | Permissions (server-enforced) | Notes |
| --- | --- | --- | --- | --- | --- |
| WARE-001 | Warehouse Overview | ✅ Implemented | `/warehouse` | `WAREHOUSE_VIEW` | Warehouse selector (multi-warehouse ready, single focused), summary cards |
| WARE-002 | Warehouse Details | ✅ Implemented | `/warehouse` (header card) | `WAREHOUSE_VIEW` | Code, name, address, status |
| WARE-003 | Rack Management | ✅ Implemented | `/warehouse` → rack cards + create form | `LOCATION_CREATE`/`LOCATION_EDIT` | Rack code + configurable shelf count (default 4) + default capacity |
| WARE-004 | Rack Detail with Shelf Positions | ✅ Implemented | rack card | `LOCATION_VIEW` | Visual shelf rows with occupancy bars |
| WARE-005 | Shelf Management | ✅ Implemented | shelf rows → config drawer | `LOCATION_EDIT` | Status (ACTIVE/BLOCKED/MAINTENANCE), capacity editing |
| WARE-006 | Shelf Capacity Configuration | ✅ Implemented | config drawer | `LOCATION_EDIT` (+`LOCATION_CAPACITY_OVERRIDE` when below occupancy) | Pair-equivalents; per-packaging rules shown; override requires mandatory reason + audit |
| WARE-007 | Location-wise Stock Overview | ✅ Implemented | rack cards (occupancy) | `LOCATION_VIEW` | Occupied/capacity per shelf, colour states |
| WARE-008 | Location Stock Details | ✅ Implemented | shelf click → drawer | `LOCATION_VIEW` | Rows per variant: available/on-hand |
| INV-001 | Inventory Dashboard | ✅ Implemented | `/inventory` (summary strip in OpeningStock module + dashboard) | `INVENTORY_VIEW` | Real aggregates only — zero when genuinely zero |
| INV-002 | Inventory Listing | ✅ Implemented | `/inventory` | `INVENTORY_VIEW` | Server-side q/stockFilter/status/sort/pagination |
| INV-003 | Variant Stock Details | ✅ Implemented | `/inventory/variants/:variantId` | `INVENTORY_VIEW` | Totals per status + all locations |
| INV-004 | Stock Ledger | ✅ Implemented | `/inventory/ledger` (+ per-variant) | `INVENTORY_LEDGER_VIEW` | Immutable entries, movement-type filter |
| INV-005 | Opening Stock Entry | ✅ Implemented | `/inventory/opening-stock` (drawer) | `INVENTORY_OPENING_STOCK` | SKU-resolve, location pick, mandatory reason, idempotency key |
| INV-006 | Bulk Opening Stock Import | ✅ Implemented | `/inventory/opening-stock` (CSV panel) | `INVENTORY_OPENING_STOCK` | Template download → preview (row errors) → commit; invalid rows never post |
| INV-007 | Stock Movement | ✅ Implemented | `/inventory/movements` | `INVENTORY_VIEW` (+`INVENTORY_MOVEMENT_CREATE` to post) | Document list with reversal action |
| INV-008 | Location Transfer | ✅ Implemented | `/inventory/movements` (drawer) | `INVENTORY_MOVEMENT_CREATE` | Partial transfers, capacity override reason field, idempotency key |
| INV-009 | Stock Adjustment | ✅ Implemented | `/inventory/adjustments` | `INVENTORY_ADJUSTMENT_CREATE` | Before/after quantities, mandatory reason, submit |
| INV-010 | Adjustment Approval | ✅ Implemented | `/inventory/adjustments` (actions) | `INVENTORY_ADJUSTMENT_APPROVE` | Approve/reject(reason)/post; self-approval blocked server-side |
| INV-011 | Physical Stock Count | ✅ Implemented | `/inventory/counts` | `INVENTORY_STOCK_COUNT` | FULL/LOCATION sessions with system-qty snapshot |
| INV-012 | Stock Count Variance Review | ✅ Implemented | count drawer | `INVENTORY_STOCK_COUNT`/`INVENTORY_STOCK_COUNT_APPROVE` | Variance per line; submit→approve→post |
| INV-013 | Low Stock Alerts | ✅ Implemented | `/inventory/alerts` | `INVENTORY_VIEW` (+`INVENTORY_THRESHOLD_EDIT` inline) | LOW_STOCK / REORDER_REQUIRED / OUT_OF_STOCK |
| INV-014 | Stock Reservation Overview | ✅ Implemented | `/inventory/reservations` | `INVENTORY_RESERVATION_MANAGE` | Reserve (idempotent ref) / release |
| BAR-001 | Barcode Label Preview | ✅ Implemented | `/barcode/labels` | `BARCODE_VIEW`/`BARCODE_GENERATE` | Code 128 PNG (authed blob loader) |
| BAR-002 | QR Label Preview | ✅ Implemented | `/barcode/labels` | same | QR = HTTPS token URL; regenerate revokes old |
| BAR-003 | Mobile Barcode Scanner | ✅ Implemented | `/scan` | `BARCODE_SCAN` | Native BarcodeDetector w/ camera-permission + manual fallback (device UAT pending) |
| BAR-004 | Barcode Lookup Result | ✅ Implemented | scanner result card | `BARCODE_SCAN` | Image, name, SKU/size, availability, all locations |
| BAR-005 | Public QR Lookup Page | ✅ Implemented | `/l/:token` (public route) | public (rate-limited) | Mobile-first; policy fields; never cost/customer data |
| BAR-006 | Barcode Lookup Settings | ✅ Implemented | `/barcode/settings` | `BARCODE_LOOKUP_SETTINGS` | Availability/location/image toggles; location opt-in warns about the trade-off |
| BAR-007 | Barcode History | ✅ Implemented | `/barcode/labels` → history modal | `BARCODE_VIEW` | Registry entries with retirement |
| MOB-001 | Mobile Inventory Search | ✅ Implemented (responsive) | `/inventory` under 640px | `INVENTORY_VIEW` | Same server-filtered list, stacked cards |
| MOB-002 | Mobile Stock Details | ✅ Implemented (responsive) | `/inventory/variants/:id` | `INVENTORY_VIEW` | Tile layout collapses to single column |
| MOB-003 | Mobile Location Lookup | ✅ Implemented (via scan/search) | scanner result → locations | `INVENTORY_VIEW` | Multi-location display enforced |
| MOB-004 | Mobile Stock Count | ✅ Implemented (responsive) | `/inventory/counts` drawer | `INVENTORY_STOCK_COUNT` | Large touch targets for counted qty |

**Phase 2 test coverage:** warehouse/rack/shelf rules, capacity enforcement + override audit, opening stock (manual + CSV preview/commit), insufficient-stock/negative attempts, transfer conservation + concurrency (no oversell), adjustment workflow incl. self-approval block, count lifecycle, reservation idempotency, ledger DB immutability, reconciliation, QR token lookup + revocation + guessing, public field policy, RBAC denials — all in `Phase2EndToEndIntegrationTest` on real PostgreSQL.

---

# SCREEN REGISTRY — Phase 3 (Purchase, Suppliers, GRN, Landed Cost & Costing)

All screens use real backend APIs (no fabricated data). "Mapped" = consolidated into a parent screen as a tab/section rather than a separate route — the mapping is recorded honestly below.

| ID | Screen | Status | Route | Permissions (server-enforced) | Notes |
| --- | --- | --- | --- | --- | --- |
| SUP-001 | Supplier Dashboard | ✅ Implemented (KPI header of directory) | `/suppliers` | `SUPPLIER_VIEW` | Live KPIs from directory totals (registered/active/blocked/China-origin) |
| SUP-002 | Supplier Directory | ✅ Implemented | `/suppliers` | `SUPPLIER_VIEW` | Search + type/origin/status filters, status badges, pagination |
| SUP-003 | Add Supplier | ✅ Implemented | `/suppliers/new` (modal on directory) | `SUPPLIER_CREATE` | Domestic/international; GSTIN/PAN validated only for country=INDIA (server-side) |
| SUP-004 | Supplier Profile | ✅ Implemented | `/suppliers/:id` | `SUPPLIER_VIEW` | Info, contacts, addresses, tax & terms; edit drawer (optimistic lock); block/unblock with reason |
| SUP-005 | Supplier Purchase History | ✅ Implemented (Profile tab) | `/suppliers/:id` → Purchase history | `SUPPLIER_VIEW` | Unified PO/GRN/return/credit-note/invoice timeline from live tables |
| SUP-006 | Supplier Outstanding | ✅ Implemented (Profile tab) | `/suppliers/:id` → Outstanding | `SUPPLIER_BALANCE_VIEW` | Opening + ledger Σ + open invoice refs; reconciles with balance ledger |
| PUR-001 | Purchase Dashboard | ✅ Implemented | `/purchase` | `PURCHASE_VIEW` | Real tiles: POs awaiting approval, to-receive, requisitions, draft GRNs, valuation |
| PUR-002 | Purchase Requisition | ✅ Implemented | `/purchase/requisitions` | `PURCHASE_VIEW` (+`PURCHASE_CREATE` to add) | List + create modal (multi-line, preferred supplier, expected price, priority) |
| PUR-003 | Requisition Details | ✅ Implemented | `/purchase/requisitions/:id` | `PURCHASE_VIEW` + workflow perms | Submit/approve/reject/cancel/convert-to-PO; conversion requires uniform preferred supplier |
| PUR-004 | Purchase Order Listing | ✅ Implemented | `/purchase/orders` | `PURCHASE_VIEW` | Status/supplier filters, received progress, values |
| PUR-005 | Create Purchase Order | ✅ Implemented | `/purchase/orders/new` | `PURCHASE_CREATE` | Unit derived from product type (SHOES→pairs); totals computed server-side |
| PUR-006 | Purchase Order Details | ✅ Implemented | `/purchase/orders/:id` | `PURCHASE_VIEW` | Lines w/ received+remaining, totals, workflow history; receiving shortcut |
| PUR-007 | Purchase Order Approval | ✅ Implemented (PO detail actions) | `/purchase/orders/:id` | `PURCHASE_APPROVE` | Approve/reject(reason)/hold/resume/close — server-enforced |
| PUR-008 | Purchase Order Print/PDF | ✅ Implemented (print view) | `/purchase/orders/:id/print` | `PURCHASE_VIEW` | Print-optimized document; browser print-to-PDF; server-side PDF generation deferred (recorded) |
| GRN-001 | Goods Receiving Dashboard | ✅ Implemented | `/purchase/receiving` | `GRN_VIEW` | GRN history with status filters |
| GRN-002 | Create Goods Receipt | ✅ Implemented | `/purchase/receiving/new?poId=` | `GRN_CREATE` | PO scaffold with ordered/received/**remaining** per line |
| GRN-003 | Barcode Receiving | ✅ Implemented (in GRN-002) | same page, scan panel | `GRN_CREATE` + `BARCODE_SCAN` for lookup | Reuses Phase 2 `/barcode/lookup/{code}`; scanned line highlighted; no duplicate barcodes |
| GRN-004 | Quality Inspection | ✅ Implemented (detail modal + GRN-005) | `/purchase/receiving/:id` → Inspect | `GRN_INSPECT` | accepted/damaged/rejected split + quarantine shelf + notes; records inspections |
| GRN-005 | GRN Details | ✅ Implemented | `/purchase/receiving/:id` | `GRN_VIEW` | Lines, inspection records, post action (single-tx posting) |
| GRN-006 | GRN History | ✅ Implemented (GRN-001 list) | `/purchase/receiving` | `GRN_VIEW` | Status filters incl. POSTED history |
| COST-001 | Purchase Cost Breakdown | ✅ Implemented | `/purchase/costs`, `/purchase/costs/:id` | `LANDED_COST_VIEW` | Charges list + per-charge allocation breakdown |
| COST-002 | Landed Cost Allocation | ✅ Implemented (modal on COST-001) | `/purchase/costs` → Allocate | `LANDED_COST_CREATE` (+APPROVE for MANUAL/post) | QUANTITY/VALUE/WEIGHT/MANUAL; exact-total allocation |
| COST-003 | Variant Average Cost | ✅ Implemented | `/costing/variants/:variantId` | `PURCHASE_COST_VIEW` | WAC balance, origin split, preserved layers, cost history |
| COST-004 | Cost History | ✅ Implemented (COST-003 section) | same page | `PURCHASE_COST_VIEW` | Immutable event trail with before→after values |
| PRET-001 | Purchase Return Listing | ✅ Implemented | `/purchase/returns` | `PURCHASE_RETURN_VIEW` | Status filters, qty/value, GRN reference |
| PRET-002 | Create Purchase Return | ✅ Implemented (modal) | `/purchase/returns` → + New | `PURCHASE_RETURN_CREATE` | Posted-GRN picker; eligibility shows accepted max |
| PRET-003 | Purchase Return Details | ✅ Implemented | `/purchase/returns/:id` | `PURCHASE_RETURN_VIEW` | Lines + reversal rates; approve/post workflow |
| PRET-004 | Supplier Credit Notes | ✅ Implemented | `/purchase/credit-notes` | `PURCHASE_RETURN_VIEW` | Auto-created references from posted returns |
| (bonus) | Supplier Invoice References | ✅ Implemented | `/purchase/invoices` | `SUPPLIER_BALANCE_VIEW` (+`SUPPLIER_EDIT` to record) | Payable foundation: remaining computed; void with compensating ledger entry |
| MOB-001 | Mobile Goods Receiving | ✅ Responsive variant | `/purchase/receiving/new` | `GRN_CREATE` | Single-column responsive layout of GRN-002 |
| MOB-002 | Mobile Barcode Receiving | ✅ Responsive variant | scan panel of GRN-002 | `GRN_CREATE` | Scan→identify→qty on touch layouts |
| MOB-003 | Mobile Quality Inspection | ✅ Responsive variant | inspect modal of GRN-005 | `GRN_INSPECT` | Split-entry fields collapse to one column |

**Test coverage per screen** is at API level in `Phase3EndToEndIntegrationTest` (17 scenarios incl. RBAC denials, concurrency, ledger reconciliation) + 39 backend unit tests + 19 Vitest tests. Playwright browser E2E: NOT IMPLEMENTED in Phase 3 (recorded in PROCUREMENT_TEST_PLAN.md §4).

---

# SCREEN REGISTRY — Phase 4 (Retail POS)

All POS screens use real APIs; the sidebar entries appear only for users holding POS permissions.

| ID | Screen | Status | Route | Permissions (server-enforced) | Notes |
| --- | --- | --- | --- | --- | --- |
| POS-001 | Main POS Billing | ✅ Implemented | `/pos` | `POS_ACCESS` (+`POS_CREATE_SALE` to bill) | Two-panel counter layout: left search/barcode/results, right cart; keyboard-first; register + open-shift badges |
| POS-002 | Product Search | ✅ Implemented (POS-001 left panel) | same | `POS_ACCESS` | SKU/name/article/colour search with live SELLABLE stock per warehouse; out-of-stock tiles disabled |
| POS-003 | Barcode Scanner | ✅ Implemented (POS-001 scan input) | same | `POS_ACCESS` | USB-scanner (keyboard wedge) Enter-to-add; repeated scan raises qty; unknown → clear error |
| POS-004 | Cart Management | ✅ Implemented (POS-001 right panel) | same | `POS_CREATE_SALE` | inline qty edit, remove, invoice discount, hold/resume with held-bill list |
| POS-005 | Payment Checkout | ✅ Implemented (modal) | `/pos` → Collect payment | `POS_PROCESS_PAYMENT` | cash (tendered/change due), UPI/card references required, up to 3-way split; Σ must equal payable |
| POS-006 | Invoice Preview | ✅ Implemented (modal) | post-checkout + reprint | view; reprint `POS_REPRINT_INVOICE` | A4 + 80 mm/58 mm thermal layouts, print button; GST breakdown when enabled |
| POS-007 | Sales History | ✅ Implemented | `/pos/sales` | `POS_ACCESS` | filters: invoice/customer, mobile, status, payment status; paginated |
| POS-008 | Sales Details | ✅ Implemented | `/pos/sales/:id` | `POS_ACCESS` | items + payments (verify/fail for `POS_VERIFY_UPI`), reprint, cancel (`POS_CANCEL_SALE`), returns list |
| POS-009 | Sales Return | ✅ Implemented | `/pos/sales/:id/return` | `POS_CREATE_RETURN` | eligibility-capped quantities, condition select, refund method/reference, exchange guidance |
| POS-010 | Exchange Management | ✅ Implemented (guided workflow) | return page banner + new bill | `POS_CREATE_RETURN` + `POS_CREATE_SALE` | return → post → new bill for exchanged items → difference collected at counter |
| POS-011 | Cash Register | ✅ Implemented | `/pos/shifts` | `POS_ACCESS` (+`POS_OPEN_SHIFT` to open) | open shifts with float, cash movements (in/out/expense), shift history with variance |
| POS-012 | Shift Closing | ✅ Implemented (modal) | `/pos/shifts` → Close | `POS_CLOSE_SHIFT` (+manager approval over limit) | expected vs counted vs variance; manager approval enforced server-side over configured limit |
| POS-013 | Daily Sales Report | ✅ Implemented (Reports tab) | `/pos/reports` | `POS_VIEW_SALES_REPORT` | gross/discounts/tax/net/collected/outstanding/refunds/cancelled + method split — real aggregates |
| POS-014 | Product Sales Report | ✅ Implemented (Reports tab) | same | `POS_VIEW_SALES_REPORT` | sold/value/returns/net per SKU |
| POS-015 | Cashier Report | ✅ Implemented (Reports tab) | same | `POS_VIEW_CASHIER_REPORT` | per-cashier invoices/value/discounts/collections/methods/refunds |
| POS-016 | POS Settings | ✅ Implemented | `/pos/settings` | `POS_ACCESS` (edit `POS_MANAGE_SETTINGS`) | GST foundation toggles, rates, seller state, discount + variance limits, invoice text, registers |
