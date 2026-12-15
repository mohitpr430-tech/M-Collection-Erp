#!/usr/bin/env python3
"""Insert @ResponseStatus(HttpStatus.CREATED) above the create endpoints."""
import re, pathlib

edits = [
    ("src/main/java/com/mcollection/erp/supplier/SupplierController.java",
     "    public SupplierDtos.View create(@RequestBody SupplierDtos.CreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/purchase/RequisitionController.java",
     "    public PurchaseDtos.RequisitionView create(@RequestBody PurchaseDtos.RequisitionCreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/purchase/PurchaseOrderController.java",
     "    public PurchaseDtos.PoView create(@RequestBody PurchaseDtos.PoCreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/purchase/PurchaseOrderController.java",
     "    public PurchaseDtos.PoView createFromRequisition(@PathVariable UUID requisitionId,"),
    ("src/main/java/com/mcollection/erp/grn/GrnController.java",
     "    public GrnDtos.View create(@RequestBody GrnDtos.CreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/landedcost/LandedCostController.java",
     "    public LandedCostDtos.ChargeView create(@RequestBody LandedCostDtos.ChargeCreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/returns/PurchaseReturnController.java",
     "    public ReturnDtos.ReturnView create(@RequestBody ReturnDtos.ReturnCreateRequest req) {"),
    ("src/main/java/com/mcollection/erp/payable/PayableController.java",
     "    public Map<String, Object> create(@RequestBody CreateInvoiceRequest req) {"),
]

root = pathlib.Path(".")
for rel, anchor in edits:
    p = root / rel
    src = p.read_text()
    if "CREATED" in src and anchor in src and f"@ResponseStatus(HttpStatus.CREATED)\n{anchor}" in src:
        print("already", rel)
        continue
    if anchor not in src:
        print("ANCHOR MISSING in", rel, ":", anchor[:60]); continue
    src = src.replace(anchor, "    @ResponseStatus(HttpStatus.CREATED)\n" + anchor, 1)
    if "import org.springframework.http.HttpStatus;" not in src:
        src = src.replace("import org.springframework.http.ResponseEntity;",
                          "import org.springframework.http.HttpStatus;\nimport org.springframework.http.ResponseEntity;", 1)
        if "import org.springframework.http.HttpStatus;" not in src:
            src = src.replace("import org.springframework.http.HttpHeaders;", "import org.springframework.http.HttpHeaders;", 1)
            src = re.sub(r"(import org\.springframework\.web\.bind\.annotation\.RestController;)",
                         r"import org.springframework.http.HttpStatus;\n\1", src, count=1)
    p.write_text(src)
    print("patched", rel)
