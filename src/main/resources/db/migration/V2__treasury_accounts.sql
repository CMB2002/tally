-- One treasury (settlement) account per supported currency. Ids embed the ISO-4217 numeric code.
INSERT INTO accounts (id, owner, type, currency, balance, status, version, created_at, updated_at) VALUES
    ('00000000-0000-0000-0000-000000000840', 'system', 'TREASURY', 'USD', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000978', 'system', 'TREASURY', 'EUR', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000826', 'system', 'TREASURY', 'GBP', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
    ('00000000-0000-0000-0000-000000000392', 'system', 'TREASURY', 'JPY', 0, 'ACTIVE', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);
