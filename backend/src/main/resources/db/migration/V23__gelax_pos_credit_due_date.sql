-- Add optional due_date for Credit / Pay Later POS invoices
ALTER TABLE pos_carts
    ADD COLUMN IF NOT EXISTS due_date DATE;

ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS due_date DATE;
