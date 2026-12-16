-- Phase 5 follow-up: the field-sales workflow is "salesperson initiates a
-- wholesale return for an assigned customer, manager approves it" — the
-- return-create endpoints (eligibility view + POST /wholesale/returns) are
-- gated on WHOLESALE_RETURN_CREATE, which the SALESPERSON seed omitted.
-- Approval stays manager-only (WHOLESALE_RETURN_APPROVE) and posting stays
-- CREDIT_NOTE_CREATE-only.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code = 'WHOLESALE_RETURN_CREATE'
WHERE r.code = 'SALESPERSON'
ON CONFLICT DO NOTHING;
