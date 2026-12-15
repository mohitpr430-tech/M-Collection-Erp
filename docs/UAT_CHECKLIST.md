# UAT CHECKLIST — Phase 1 (M COLLECTION ERP)

Environment: staging via `docker compose up -d --build`, or sandbox quick start. Sign in with the bootstrap Super Admin, **change the password at first login** (enforced).

## A. Authentication & account security
- [ ] AUTH-001: login with correct credentials → redirected to dashboard; session survives reload (token) and dies on sign-out
- [ ] AUTH-001: wrong password → generic error; 5 failures → 15-minute lock; 11th attempt inside a minute from one IP → 429
- [ ] AUTH-002: forgot-password with existing and with unknown email → **identical** response text; reset link/token works once, second use rejected
- [ ] CORE-004: change own password → other sessions revoked; must-change-password banner shows for bootstrap/temp accounts
- [ ] Deactivated user's open session stops working immediately (server returns 401)

## B. RBAC (verify server-side, not just hidden buttons)
- [ ] As READ_ONLY_USER: products/categories visible; create buttons absent; direct API POST returns 403
- [ ] As PRODUCT_MANAGER: can manage catalog; **cannot** open user list, roles, or cost endpoints (403 via API too)
- [ ] As FINANCE_USER: can view `/variants/{id}/cost`; PRODUCT_MANAGER cannot
- [ ] As SALES_USER: sees prices (POS readiness) but has no create/generate permissions
- [ ] Administrator cannot deactivate themselves or the Super Admin

## C. Catalog
- [ ] PROD-005: create root + child categories; move a child; archive parent with children → blocked with reason; duplicate code → 409
- [ ] PROD-006: create brand; duplicate (case-insensitive) → 409; archive/restore
- [ ] PROD-007: create attribute with options (SIZE type), bind to a category as required; verify inheritance on child categories (marked "inherited")

## D. Products, variants, SKU, barcode
- [ ] PROD-002: create SHOES product with category/brand/origin; product-level required attributes enforced; duplicate product code → 409
- [ ] PROD-003/008: add variants UK 8 + UK 9 White Box; duplicate size/colour/packaging → 409
- [ ] Activate product **before** any variant SKU → 422 with explanation
- [ ] PROD-009: generate SKU → format follows the configured template (e.g. `MC-SHO-CH-SMB-SMK1-WHITE-UK08`); second generate without force → 409; SKU contains **no warehouse/rack data**
- [ ] Two operators generate SKUs concurrently → all distinct (automated in CI too)
- [ ] PROD-010: generate barcode → CODE128 from SKU; PNG preview renders; regenerate retires the old code (history kept); **public lookup** (QR URL, Google Lens) shows name/SKU/size/image only — **no price, cost or customer data**
- [ ] PROD-011: upload JPEG/PNG/WebP ≤5 MB; first image becomes main; oversize/unsupported/executable files rejected; delete main image clears reference
- [ ] Activation succeeds once a variant has a SKU

## E. Import / export
- [ ] PROD-012: download template; upload a file with 1 invalid row (duplicate dimension) → AWAITING_REVIEW with row-level errors; commit → only valid rows applied, single transaction; commit twice → 409; export contains the imported rows

## F. Audit & compliance
- [ ] USER-005/PROD-013: product creation, SKU generation, price change, import commit all appear with actor, timestamp, correlation ID
- [ ] Attempting `UPDATE audit_logs` directly in SQL fails (append-only trigger)
- [ ] Price change records history (old → new, reason)

## G. Responsive & design
- [ ] 375 px viewport: sidebar becomes a drawer; KPI cards stack single-column; tables scroll inside their card; no horizontal page scroll
- [ ] Tablet 768 px: two-column grids; topbar search visible
- [ ] Empty database shows the honest empty state with setup instructions — no fabricated KPIs
