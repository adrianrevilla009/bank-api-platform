CREATE TABLE account (
    id         UUID PRIMARY KEY,
    owner_id   UUID           NOT NULL,
    iban       VARCHAR(34)    NOT NULL UNIQUE,
    status     VARCHAR(10)    NOT NULL,
    currency   VARCHAR(3)     NOT NULL,
    balance    NUMERIC(18, 2) NOT NULL,
    held       NUMERIC(18, 2) NOT NULL DEFAULT 0,
    version    BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX idx_account_owner ON account (owner_id);

CREATE TABLE hold (
    id              UUID PRIMARY KEY,
    account_id      UUID           NOT NULL REFERENCES account (id),
    amount          NUMERIC(18, 2) NOT NULL,
    reference       VARCHAR(140),
    status          VARCHAR(10)    NOT NULL,
    idempotency_key UUID           NOT NULL UNIQUE,
    created_at      TIMESTAMPTZ    NOT NULL
);

CREATE TABLE movement (
    id          UUID PRIMARY KEY,
    account_id  UUID           NOT NULL REFERENCES account (id),
    booked_at   TIMESTAMPTZ    NOT NULL,
    amount      NUMERIC(18, 2) NOT NULL,
    direction   VARCHAR(6)     NOT NULL,
    description VARCHAR(140)
);
CREATE INDEX idx_movement_account_booked ON movement (account_id, booked_at DESC, id DESC);

-- Bandeja de entrada: un evento ya procesado no se vuelve a aplicar (consumidor idempotente).
CREATE TABLE inbox (
    event_id     VARCHAR(64) PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);
