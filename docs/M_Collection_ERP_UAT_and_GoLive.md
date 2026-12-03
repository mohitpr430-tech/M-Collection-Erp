# M Collection ERP — UAT Script & Go-Live Checklist
## Phase 10 (UAT readiness) — run this end-to-end before switching the shop over

| | |
|---|---|
| **Site** | mcollection.local (this bench) — production: same app, HTTPS host |
| **Prereq** | All Phase 1–9 + add-on audits ALL OK (evidence JSONs in `download/`) |
| **Test data state** | Audit artifacts removed; demo catalogue + Jordan Fragment showcase + credit seeds + workflow demos kept; integration log emptied; till reopened with ₹50,000 cash |

---

## PART A — Daily retail flow (the money path)

**A1. Receive stock to a shelf with a row**
1. Stock Entry → Material Receipt → e.g. 10 × MC-SNK-001-BLK-UK9 → Target Warehouse `MC-SH-12 - MC`, **MC Target Row** `SH12-R01`.
2. **Expected**: submitted; Scan Shelf (A3) shows the pair count at SH12-R01.

**A2. Intake a new shoe (Modules 2 + Quality)**
1. MC Footwear Intake → Brand `Nike`, Model `Air Force 1`, Edition `STD`, **Quality `Indian`**, Main `White`, Sole `White`, Ankle `Low`, UK `8`, price, row `SH12-R02` → Save → Submit.
2. **Expected**: SKU `NK-AF1-STD-IND-WHT-WHT-LO-UK08` appears read-only; Item created; QR + barcode PNGs under `public/images/variant-labels/`; repeat with Quality `Vietnam` → separate SKU `...-VNM-...`.
3. Try submitting the exact same intake again → **Expected**: "Duplicate SKU" rejection.

**A3. Scan with the Android phone (Module 3)**
1. Phone on the same network → log into the ERP → **/app/mc-scanner** → Start Camera → allow permission → scan the display-label QR of the Jordan Fragment Indian UK 8.
2. **Expected**: photo, QUALITY: INDIAN badge, full details, `SHELF: SHxx-Ryy — AVAILABLE: N PAIRS`, price, locations list — **no browser redirect, no external link**.
3. Torch toggle on/off; switch camera from the picker; tap **Scan Shelf**, scan a shelf-row label → expected row-tagged stock table.
4. Deny camera permission (or turn Wi-Fi off) → manual search field still finds the shoe.

**A4. Sell through POS (Modules 1 + 6)**
1. From the scan result tap **Open POS Billing** → POS opens on MC Shop Till 1.
2. Add the scanned variant ×1 → payment Cash → Submit.
3. **Expected**: invoice submits; stock NOT yet deducted (reserved); POS Closing Entry → Consolidated Sales Invoice created; **stock decreases exactly once** (Bin check before/after); GL shows Cash/Debtors, CGST/SGST split, Sales, COGS.
4. Scan the same QR again → available count dropped by 1 at the same row.

**A5. Returns (Phase 7 flow)**
1. MC Return Request for the POS invoice (reason Defective) → Approve → Receive Goods (shelf → Returns Holding) → Record Inspection `Damaged-Unsellable` → set Resolution `Refunded` → Resolve.
2. **Expected**: Payment Entry created for the invoice rate; goods in Damaged Goods; state Resolved. Try a Material Issue out of Returns Holding without a linked request → **blocked by the inspection gate**.

## PART B — GST ON/OFF (Module 1)

**B1. GST ON (normal sale)**: POS invoice with the GST template → tax rows computed from the template (never hardcoded); document type Tax Invoice; snapshot saved.

**B2. Prohibited GST OFF**: same taxable sale with `mc_gst_mode = GST OFF` as Administrator (authorized) → **Expected**: rejected — "the company is GST-registered and the items are taxable".

**B3. Permitted GST OFF**: put an exempt HSN on MC GST Settings (e.g. a genuinely exempt item) → GST OFF sale → **Expected**: taxes cleared, Bill of Supply, reason mandatory, snapshot shows "taxes removed". A non-authorized user attempting GST OFF → rejected.

**B4. Return mode mismatch**: return against a GST-ON invoice with GST OFF → rejected.

## PART C — Storefront APIs (Phase 9; UAT with curl/postman or the Next.js dev)

- `create_order` twice with the same `external_order_id` → second call returns the same order + `idempotent_replay: true`; only one Sales Order exists.
- Order with `reserve: true` → native Stock Reservation Entry holds the bin; leave it >7 days (or run the nightly job) → released.
- `payment_webhook` with a wrong amount → rejected + Notification + invoice untouched; correct amount → Payment Entry + invoice Paid; duplicate → replayed, no second Payment Entry.
- `order_status` by external id → status/payment tracking.

## PART D — Automation (Phase 8)

- Nightly reservation release, morning low-stock scan (alert when a bin < its Item Reorder level), COD mismatch alert (RTO shipment), daily channel digest, pending-payment reminders — each leaves a row in `logs/mc_automation.log` + Notification Log/Email Queue.

## PART E — Reports (owner's daily view)

MC Channel Sales, MC Item Velocity (Fast/Slow/Dead), MC Pending Payments (outstanding + overdue days), MC COD Reconciliation (Forward Matched / RTO Pending / Mismatch), plus quality-wise filtering on Item list (`mc_quality_category`) and shelf-wise stock via the scanner.

---

## Go-live checklist

1. **Hosting**: move the bench to the production host; **HTTPS is mandatory** for camera access (get a certificate; browsers require secure context for `getUserMedia`).
2. **Email**: replace the local outbox with the shop's real SMTP (Email Account); test one Notification end-to-end.
3. **Company/GST**: enter the real GSTIN + verify the IC tax templates against the CA's chart; fill MC GST Settings exempt-HSN list only with genuinely exempt codes.
4. **Naming codes**: review MC Naming Code — the auto-suggested abbreviations (e.g. NIK for Nike) can be corrected BEFORE creating real series; codes are frozen into SKUs once used.
5. **Shelves**: walk the shop and correct any shelf/row numbering vs the physical layout; print shelf labels + display labels (MC Shelf Label / MC Product Label print formats).
6. **Users & roles**: create real staff users; Stock User (floor + scanner), Stock Manager (write-offs, corrections, moves), Accounts Manager (GST OFF authority); remove the demo Administrator sharing.
7. **Data**: confirm opening stock (Stock Reconciliation) per shelf/row; clear the demo credit-seed invoices if real receivables start fresh (keep them only if demoing).
8. **Backups**: schedule `bench --site mcollection.local backup --with-files` daily off-site; keep `srv/recovery/full_dump_v3.sql` as the seed reference.
9. **PWA**: the scanner works in mobile browsers; if an installed-app icon is wanted, add a PWA manifest later (optional, does not affect the flow).
10. **Re-run the audits** after any version bump: all six `scripts/audit_*.py` must stay ALL OK.

---

## Known limitations (carried from the build)
- Label QRs encode the variant ID only — shelf location always comes live from the ledger (by design; moving stock updates the scan result automatically).
- POS stock posts at closing (v16 semantics) — the till view shows reserved quantities until the session is closed.
- `audit_inventory`'s seed-quantity expectations reflect Phase 4 and will be re-baselined at go-live data entry.
