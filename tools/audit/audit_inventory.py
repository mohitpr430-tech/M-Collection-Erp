# audit_inventory.py — shared helpers for the M Collection ERP machine-verified
# audit suites (audit_pos, audit_reports, audit_integrations, audit_addons).
#
# PROVENANCE: the original file was lost when the development sandbox was
# recycled. The helpers below were reconstructed deterministically from the
# call-sites in the surviving suite scripts (contract: AUDIT_DIR, check(),
# results, vcode()). `vcode` is best-effort and FAILS LOUDLY (raises) when no
# variant matches — it never guesses. Re-verify on a restored bench.

import json
import os

# Evidence directory. Override with MC_AUDIT_DIR (the original sandbox runs
# wrote their evidence JSONs to /home/z/my-project/download).
AUDIT_DIR = os.environ.get(
    "MC_AUDIT_DIR",
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "audit_evidence"),
)

results = []


def check(name, ok, detail=""):
    """Record one verification point; appends to `results` and prints."""
    ok = bool(ok)
    results.append(
        {"check": name, "ok": ok, "detail": "" if detail is None else str(detail)}
    )
    line = ("PASS " if ok else "FAIL ") + name
    if detail:
        line += " -- " + str(detail)
    print(line)
    return ok


def vcode(template, *parts):
    """Resolve the variant Item code of `template` from attribute parts.

    RECONSTRUCTED — original implementation lost. Accepted shapes:
      vcode(template, attr_name, value, value, ...)
          odd count: the first named attribute consumes the first value and
          the remaining values map positionally onto the template's remaining
          variant attributes (order = Item Variant Attribute idx)
      vcode(template, attr_name, value, attr_name, value)
          even count: strict (attribute, value) pairs

    Raises if no variant matches — never guesses.
    """
    import frappe

    attrs = frappe.get_all(
        "Item Variant Attribute",
        filters={"parenttype": "Item", "parent": template},
        fields=["attribute"],
        order_by="idx asc",
        pluck="attribute",
    )
    if not attrs:
        # Not a template (or no variant attributes): the code is its own code.
        return template

    if len(parts) % 2 == 0:
        wanted = dict(zip(parts[0::2], parts[1::2]))
    else:
        named, rest = parts[0], parts[1:]
        if len(rest) != len(attrs):
            raise ValueError(
                "vcode: template %s has %d attributes, got %d values"
                % (template, len(attrs), len(rest))
            )
        wanted = {named: rest[0]}
        for attr, val in zip(attrs[1:], rest[1:]):
            wanted[attr] = val

    unknown = set(wanted) - set(attrs)
    if unknown:
        raise ValueError(
            "vcode: unknown attributes %s for template %s (has %s)"
            % (sorted(unknown), template, attrs)
        )

    candidates = frappe.get_all("Item", filters={"variant_of": template}, pluck="name")
    for code in candidates:
        rows = frappe.get_all(
            "Item Variant Attribute",
            filters={"parenttype": "Item", "parent": code},
            fields=["attribute", "attribute_value"],
        )
        got = {r["attribute"]: r["attribute_value"] for r in rows}
        if all(got.get(k) == v for k, v in wanted.items()):
            return code
    raise ValueError(
        "vcode: no variant of %s matches %s (candidates: %s)"
        % (template, wanted, candidates)
    )
