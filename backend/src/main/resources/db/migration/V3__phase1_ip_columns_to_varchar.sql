-- V3__phase1_ip_columns_to_varchar.sql
-- JPA maps IP addresses as strings; PostgreSQL inet rejects varchar inserts
-- without explicit casts. varchar(45) covers IPv4 and IPv6 text forms and
-- keeps validation at the application boundary (clientIp parsing).

ALTER TABLE user_sessions        ALTER COLUMN ip_address    TYPE varchar(45);
ALTER TABLE password_reset_tokens ALTER COLUMN requested_ip TYPE varchar(45);
ALTER TABLE audit_logs           ALTER COLUMN ip_address    TYPE varchar(45);
ALTER TABLE security_events      ALTER COLUMN ip_address    TYPE varchar(45);
