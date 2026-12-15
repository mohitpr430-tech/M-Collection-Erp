-- V5__phase1_sku_sequence_version.sql
-- SkuSequence uses JPA optimistic locking (@Version); the table needs the column.
ALTER TABLE sku_sequences ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
