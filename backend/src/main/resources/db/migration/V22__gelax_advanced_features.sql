-- GELAX ERP Advanced Features: HSN code, POS Sales Channels, Extended Customer Address,
-- Payment Methods (BANK_TRANSFER, COD, OTHER), and Payment Statuses (UNPAID, COD_DUE)

ALTER TABLE products
    ADD COLUMN IF NOT EXISTS hsn_code VARCHAR(20);

ALTER TABLE pos_carts
    ADD COLUMN IF NOT EXISTS sales_channel VARCHAR(40) NOT NULL DEFAULT 'PHYSICAL_SHOP',
    ADD COLUMN IF NOT EXISTS customer_address VARCHAR(300),
    ADD COLUMN IF NOT EXISTS customer_city VARCHAR(100),
    ADD COLUMN IF NOT EXISTS customer_village VARCHAR(100),
    ADD COLUMN IF NOT EXISTS customer_pincode VARCHAR(20);

ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS sales_channel VARCHAR(40) NOT NULL DEFAULT 'PHYSICAL_SHOP',
    ADD COLUMN IF NOT EXISTS customer_address VARCHAR(300),
    ADD COLUMN IF NOT EXISTS customer_city VARCHAR(100),
    ADD COLUMN IF NOT EXISTS customer_village VARCHAR(100),
    ADD COLUMN IF NOT EXISTS customer_pincode VARCHAR(20);

ALTER TABLE sales DROP CONSTRAINT IF EXISTS sales_payment_status_check;
ALTER TABLE sales ADD CONSTRAINT sales_payment_status_check
    CHECK (payment_status IN ('PENDING', 'PARTIALLY_PAID', 'PAID', 'UNPAID', 'COD_DUE', 'REFUND_PROCESSING', 'REFUNDED'));

ALTER TABLE sale_payments ALTER COLUMN method TYPE VARCHAR(30);
ALTER TABLE sale_payments DROP CONSTRAINT IF EXISTS sale_payments_method_check;
ALTER TABLE sale_payments ADD CONSTRAINT sale_payments_method_check
    CHECK (method IN ('CASH', 'UPI', 'CARD', 'BANK_TRANSFER', 'COD', 'OTHER'));

CREATE INDEX IF NOT EXISTS idx_sales_channel_created ON sales(sales_channel, created_at DESC);
