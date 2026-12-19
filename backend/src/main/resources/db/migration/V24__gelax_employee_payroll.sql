-- GELAX ERP Employee Salary & Payroll Management
CREATE SEQUENCE IF NOT EXISTS employee_code_seq START WITH 1004 INCREMENT BY 1;

CREATE TABLE IF NOT EXISTS employees (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id               UUID NOT NULL REFERENCES companies(id),
    employee_code            VARCHAR(30) NOT NULL,
    full_name                VARCHAR(160) NOT NULL,
    mobile                   VARCHAR(40),
    department               VARCHAR(100) NOT NULL,
    designation              VARCHAR(100),
    joining_date             DATE,
    monthly_salary           NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (monthly_salary >= 0),
    salary_payment_day       INT NOT NULL DEFAULT 5 CHECK (salary_payment_day BETWEEN 1 AND 31),
    preferred_payment_method VARCHAR(30) NOT NULL DEFAULT 'UPI',
    status                   VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    notes                    VARCHAR(500),
    created_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_employees_code UNIQUE (company_id, employee_code)
);

-- Seed initial employees idempotently (monthly_salary = 0 until configured by Admin)
INSERT INTO employees (company_id, employee_code, full_name, department, designation, monthly_salary, status)
SELECT c.id, v.code, v.name, v.dept, v.desig, 0, 'ACTIVE'
FROM companies c
CROSS JOIN (VALUES
    ('EMP-1001', 'Mohit', 'Business Management', 'Business Head'),
    ('EMP-1002', 'Sawaj Khan', 'Inventory Management', 'Inventory Manager'),
    ('EMP-1003', 'Anshul Kashyap', 'Marketing Management', 'Marketing Manager')
) AS v(code, name, dept, desig)
ON CONFLICT (company_id, employee_code) DO NOTHING;

CREATE TABLE IF NOT EXISTS employee_salaries (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id        UUID NOT NULL REFERENCES companies(id),
    employee_id       UUID NOT NULL REFERENCES employees(id),
    salary_year       INT NOT NULL,
    salary_month      INT NOT NULL CHECK (salary_month BETWEEN 1 AND 12),
    base_salary       NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (base_salary >= 0),
    advance_deduction NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (advance_deduction >= 0),
    other_deduction   NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (other_deduction >= 0),
    net_payable       NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (net_payable >= 0),
    paid_amount       NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (paid_amount >= 0),
    remaining_amount  NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (remaining_amount >= 0),
    status            VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'PARTIALLY_PAID', 'PAID', 'OVERDUE')),
    notes             VARCHAR(500),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_employee_salary_period UNIQUE (employee_id, salary_year, salary_month)
);

CREATE TABLE IF NOT EXISTS salary_payments (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    company_id         UUID NOT NULL REFERENCES companies(id),
    employee_salary_id UUID NOT NULL REFERENCES employee_salaries(id),
    employee_id        UUID NOT NULL REFERENCES employees(id),
    amount             NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    payment_date       DATE NOT NULL,
    payment_method     VARCHAR(30) NOT NULL,
    reference_no       VARCHAR(100),
    expense_record_id  UUID REFERENCES expense_records(id),
    notes              VARCHAR(500),
    created_by         UUID REFERENCES users(id),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_employee_salaries_period ON employee_salaries(salary_year, salary_month);
CREATE INDEX IF NOT EXISTS idx_salary_payments_emp ON salary_payments(employee_id, payment_date DESC);
