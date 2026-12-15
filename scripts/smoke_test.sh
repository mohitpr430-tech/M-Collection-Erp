#!/usr/bin/env bash
# M COLLECTION ERP — live API smoke test against a running backend on :8080.
# Exercises the Phase 1 golden path: RBAC, catalog, product/variant, SKU,
# barcode + public lookup safety, price history, audit, CSV import/export.
set -uo pipefail
API="http://127.0.0.1:8080/api/v1"
J() { python3 -c "import sys,json;d=json.load(sys.stdin);print(d$1)"; }
STEP() { echo "== $1"; }
TOKEN=$(cat /home/z/my-project/.tools/token 2>/dev/null || true)
if [ -z "${TOKEN}" ]; then echo "No token — login first"; exit 1; fi
AUTH="Authorization: Bearer $TOKEN"

STEP "brand create"
BRAND=$(curl -s -X POST "$API/brands" -H "$AUTH" -H 'Content-Type: application/json' -d '{"name":"Smoke Brand","code":"SMB"}')
BRAND_ID=$(echo "$BRAND" | J "['id']" 2>/dev/null || true)
if [ -z "$BRAND_ID" ]; then
  BRAND_ID=$(curl -s "$API/brands" -H "$AUTH" | python3 -c "import sys,json; d=json.load(sys.stdin); print([b['id'] for b in d if b['name']=='Smoke Brand'][0])")
fi
echo "brand id: $BRAND_ID"

STEP "duplicate brand rejected (expect 409)"
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$API/brands" -H "$AUTH" -H 'Content-Type: application/json' -d '{"name":"smoke brand"}'

STEP "category tree (seeded)"
TREE=$(curl -s "$API/categories" -H "$AUTH")
FOOTWEAR_ID=$(echo "$TREE" | python3 -c "
import sys, json
tree = json.load(sys.stdin)
for n in tree:
    if n['category']['code'] == 'FOOTWEAR':
        print(n['category']['id']); break
")
echo "footwear id: $FOOTWEAR_ID"

STEP "effective attributes for footwear"
ATTRS=$(curl -s "$API/categories/$FOOTWEAR_ID/attributes" -H "$AUTH")
SIZE_ID=$(echo "$ATTRS" | python3 -c "
import sys, json
attrs = json.load(sys.stdin)
for a in attrs:
    if a['code'] == 'shoe_size_uk': print(a['id']); break
")
COLOR_ID=$(echo "$ATTRS" | python3 -c "
import sys, json
attrs = json.load(sys.stdin)
for a in attrs:
    if a['code'] == 'color': print(a['id']); break
")
UK8=$(echo "$ATTRS" | python3 -c "
import sys, json
attrs = json.load(sys.stdin)
for a in attrs:
    if a['code'] == 'shoe_size_uk':
        for o in a['options']:
            if o['value'] == 'UK 8': print(o['id'])
")
UK9=$(echo "$ATTRS" | python3 -c "
import sys, json
attrs = json.load(sys.stdin)
for a in attrs:
    if a['code'] == 'shoe_size_uk':
        for o in a['options']:
            if o['value'] == 'UK 9': print(o['id'])
")
WHITE=$(echo "$ATTRS" | python3 -c "
import sys, json
attrs = json.load(sys.stdin)
for a in attrs:
    if a['code'] == 'color':
        for o in a['options']:
            if o['value'] == 'White': print(o['id'])
")
echo "size attr: $SIZE_ID · color attr: $COLOR_ID · UK8=$UK8 UK9=$UK9 WHITE=$WHITE"

STEP "product create (SHOES)"
CODE="SMOKE-$(date +%s)"
PRODUCT=$(curl -s -X POST "$API/products" -H "$AUTH" -H 'Content-Type: application/json' -d "{
  \"type\":\"SHOES\",\"code\":\"$CODE\",\"articleNo\":\"SMK1\",\"name\":\"Smoke Test Sneaker\",
  \"categoryId\":\"$FOOTWEAR_ID\",\"brandId\":\"$BRAND_ID\",\"origin\":\"CHINA\"}")
PRODUCT_ID=$(echo "$PRODUCT" | J "['id']")
echo "product id: $PRODUCT_ID  code: $CODE"

STEP "variant A (UK 8 White BOX)"
VA=$(curl -s -X POST "$API/products/$PRODUCT_ID/variants" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"sizeSystem":"UK","sizeValue":"UK 8","colorName":"WHITE","packaging":"BOX","origin":"CHINA","sellingPrice":4999.0,"status":"ACTIVE"}')
VA_ID=$(echo "$VA" | J "['id']")
echo "variant A: $VA_ID"

STEP "variant B (UK 9 White BOX)"
VB=$(curl -s -X POST "$API/products/$PRODUCT_ID/variants" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"sizeSystem":"UK","sizeValue":"UK 9","colorName":"WHITE","packaging":"BOX","sellingPrice":4999.0,"status":"ACTIVE"}')
VB_ID=$(echo "$VB" | J "['id']")
echo "variant B: $VB_ID"

STEP "duplicate variant rejected (expect 409)"
curl -s -o /dev/null -w '%{http_code}\n' -X POST "$API/products/$PRODUCT_ID/variants" -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"sizeSystem":"UK","sizeValue":"UK 8","colorName":"WHITE","packaging":"BOX"}'

STEP "activation without SKU rejected (expect 422)"
curl -s -o /dev/null -w '%{http_code}\n' -X PUT "$API/products/$PRODUCT_ID/status" -H "$AUTH" -H 'Content-Type: application/json' -d '{"status":"ACTIVE"}'

STEP "SKU generation (template MC-SHO-CH-SMB-SMK1-WHT-UK08)"
SKU_RES=$(curl -s -X POST "$API/variants/$VA_ID/generate-sku" -H "$AUTH")
SKU=$(echo "$SKU_RES" | J "['sku']")
echo "SKU A: $SKU"
curl -s -X POST "$API/variants/$VB_ID/generate-sku" -H "$AUTH" | J "['sku']"

STEP "barcode generation + public lookup safety"
BC=$(curl -s -X POST "$API/variants/$VA_ID/generate-barcode?symbology=CODE128" -H "$AUTH")
BC_CODE=$(echo "$BC" | J "['code']")
echo "barcode: $BC_CODE"
echo "public lookup (must NOT contain sellingPrice):"
curl -s "$API/public/lookup/$BC_CODE" | grep -q "sellingPrice" && echo "FAIL: price leaked" || echo "OK: no price exposed"
curl -s "$API/public/lookup/$BC_CODE" | python3 -m json.tool | head -8

STEP "authenticated lookup as admin (price visible)"
curl -s "$API/barcode/lookup/$BC_CODE" -H "$AUTH" | grep -q sellingPrice && echo "OK: price present for PRODUCT_VIEW" || echo "FAIL"

STEP "price change + history"
curl -s -X PUT "$API/variants/$VA_ID/price" -H "$AUTH" -H 'Content-Type: application/json' -d '{"newPrice":5499,"reason":"smoke test"}' | J "['sellingPrice']"
curl -s "$API/variants/$VA_ID/price-history" -H "$AUTH" | python3 -c "import sys,json; d=json.load(sys.stdin); print('history entries:', len(d))"

STEP "product activation now succeeds"
curl -s -o /dev/null -w '%{http_code}\n' -X PUT "$API/products/$PRODUCT_ID/status" -H "$AUTH" -H 'Content-Type: application/json' -d '{"status":"ACTIVE"}'

STEP "CSV import template + preview + commit"
curl -s "$API/products/import/template" -H "$AUTH" -o /home/z/my-project/.tools/template.csv && echo "template downloaded: $(stat -c%s /home/z/my-project/.tools/template.csv) bytes"
printf 'type,name,code,article_no,category_code,brand_name,origin,description,size_system,size_value,color_name,packaging,selling_price\nSHOES,Smoke Import,SMPI,SI1,FOOTWEAR,Smoke Brand,CHINA,imported,UK,UK 10,BLACK,BOX,3999\nSHOES,Smoke Import,SMPI,SI1,FOOTWEAR,Smoke Brand,CHINA,imported,UK,UK 11,BLACK,BOX,3999\n' > /home/z/my-project/.tools/import.csv
JOB=$(curl -s -X POST "$API/products/import" -H "$AUTH" -F "file=@/home/z/my-project/.tools/import.csv;type=text/csv")
JOB_ID=$(echo "$JOB" | J "['id']")
echo "job: $(echo "$JOB" | python3 -c "import sys,json;d=json.load(sys.stdin);print(d['status'], d['validRows'], 'valid /', d['errorRows'], 'errors')")"
curl -s -X POST "$API/products/import/$JOB_ID/commit" -H "$AUTH" | J "['status']"

STEP "CSV export contains imported code"
curl -s "$API/products/export" -H "$AUTH" | grep -q "SMPI" && echo "OK: export contains SMPI" || echo "FAIL: SMPI missing"

STEP "audit log reflects actions"
curl -s "$API/audit-logs?entityType=PRODUCT&entityId=$PRODUCT_ID" -H "$AUTH" | python3 -c "
import sys, json
d = json.load(sys.stdin)
print('audit entries for product:', d['totalElements'])
for e in d['content'][:5]:
    print(' -', e['action'], 'by', e['actorUsername'])
"

STEP "RBAC: sales user denied user list (expect 403)"
SMOKE_TOKEN=$(curl -s -X POST "$API/auth/login" -H 'Content-Type: application/json' -d '{"email":"smoke-pm@mcollection.in","password":"SmokePM!2026"}' | J "['token']")
curl -s -o /dev/null -w '%{http_code}\n' "$API/users" -H "Authorization: Bearer $SMOKE_TOKEN"

STEP "Dashboard stats"
curl -s "$API/dashboard" -H "$AUTH" | python3 -m json.tool | head -14

echo "SMOKE COMPLETE"
