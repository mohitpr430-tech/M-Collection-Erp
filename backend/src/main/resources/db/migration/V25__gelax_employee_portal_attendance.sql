-- GELAX ERP Employee Portal: Attendance & Responsibilities / Work Handled
ALTER TABLE employees
    ADD COLUMN IF NOT EXISTS assigned_area VARCHAR(160),
    ADD COLUMN IF NOT EXISTS responsibilities TEXT;

UPDATE employees
SET assigned_area = 'Business Management',
    responsibilities = 'Overall business operations, vendor & finance approvals, pricing strategy'
WHERE employee_code = 'EMP-1001' AND responsibilities IS NULL;

UPDATE employees
SET assigned_area = 'Inventory & Warehouse',
    responsibilities = 'Stock receiving, rack/shelf allocation, QR labeling, dispatch verification'
WHERE employee_code = 'EMP-1002' AND responsibilities IS NULL;

UPDATE employees
SET assigned_area = 'Marketing & Online Channels',
    responsibilities = 'LNKICKS & 10A QUALITY website orders, Meesho & reseller coordination, promotions'
WHERE employee_code = 'EMP-1003' AND responsibilities IS NULL;

CREATE TABLE IF NOT EXISTS employee_attendance (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id      UUID NOT NULL REFERENCES companies(id),
    employee_id     UUID NOT NULL REFERENCES employees(id),
    attendance_date DATE NOT NULL,
    status          VARCHAR(20) NOT NULL CHECK (status IN ('PRESENT', 'HALF_DAY', 'ABSENT', 'LEAVE')),
    work_summary    VARCHAR(500),
    marked_by       UUID REFERENCES users(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_employee_attendance_day UNIQUE (employee_id, attendance_date)
);

CREATE INDEX IF NOT EXISTS idx_employee_attendance_date ON employee_attendance(attendance_date DESC);
