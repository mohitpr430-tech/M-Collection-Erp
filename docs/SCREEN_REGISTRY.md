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
