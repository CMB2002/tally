-- Ledger schema. Portable between PostgreSQL and H2 (PostgreSQL mode).
-- Invariants are enforced in the database too, not only in application code.

CREATE TABLE accounts (
    id          UUID          PRIMARY KEY,
    owner       VARCHAR(100)  NOT NULL,
    type        VARCHAR(16)   NOT NULL,
    currency    VARCHAR(3)    NOT NULL,
    balance     NUMERIC(19,4) NOT NULL,
    status      VARCHAR(16)   NOT NULL,
    version     BIGINT        NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_accounts_type     CHECK (type IN ('CUSTOMER', 'TREASURY')),
    CONSTRAINT ck_accounts_status   CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    CONSTRAINT ck_accounts_overdraft CHECK (type = 'TREASURY' OR balance >= 0)
);

CREATE INDEX ix_accounts_owner_type ON accounts (owner, type);
CREATE INDEX ix_accounts_type_currency ON accounts (type, currency);

CREATE TABLE transfers (
    id                 UUID          PRIMARY KEY,
    kind               VARCHAR(16)   NOT NULL,
    initiated_by       VARCHAR(100)  NOT NULL,
    idempotency_key    VARCHAR(100)  NOT NULL,
    request_hash       VARCHAR(64)   NOT NULL,
    source_account_id  UUID          NOT NULL REFERENCES accounts (id),
    target_account_id  UUID          NOT NULL REFERENCES accounts (id),
    amount             NUMERIC(19,4) NOT NULL,
    currency           VARCHAR(3)    NOT NULL,
    reference          VARCHAR(140),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ux_transfers_idempotency UNIQUE (initiated_by, idempotency_key),
    CONSTRAINT ck_transfers_kind        CHECK (kind IN ('TRANSFER', 'DEPOSIT', 'WITHDRAWAL')),
    CONSTRAINT ck_transfers_amount      CHECK (amount > 0),
    CONSTRAINT ck_transfers_distinct    CHECK (source_account_id <> target_account_id)
);

CREATE TABLE ledger_entries (
    id             UUID          PRIMARY KEY,
    transfer_id    UUID          NOT NULL REFERENCES transfers (id),
    account_id     UUID          NOT NULL REFERENCES accounts (id),
    direction      VARCHAR(6)    NOT NULL,
    amount         NUMERIC(19,4) NOT NULL,
    currency       VARCHAR(3)    NOT NULL,
    balance_after  NUMERIC(19,4) NOT NULL,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_entries_direction CHECK (direction IN ('DEBIT', 'CREDIT')),
    CONSTRAINT ck_entries_amount    CHECK (amount > 0),
    CONSTRAINT ux_entries_leg       UNIQUE (transfer_id, direction)
);

CREATE INDEX ix_entries_account_created ON ledger_entries (account_id, created_at DESC, id DESC);

CREATE TABLE outbox_events (
    id            UUID          PRIMARY KEY,
    aggregate_id  UUID          NOT NULL,
    event_type    VARCHAR(100)  NOT NULL,
    payload       VARCHAR(4000) NOT NULL,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at  TIMESTAMP WITH TIME ZONE,
    attempts      INT           NOT NULL DEFAULT 0
);

CREATE INDEX ix_outbox_pending ON outbox_events (published_at, created_at);
