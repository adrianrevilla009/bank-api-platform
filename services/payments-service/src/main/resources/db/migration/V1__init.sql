CREATE TABLE payment (
    id                UUID PRIMARY KEY,
    owner_id          UUID           NOT NULL,
    debtor_account_id UUID           NOT NULL,
    creditor_iban     VARCHAR(34)    NOT NULL,
    amount            NUMERIC(18, 2) NOT NULL,
    currency          VARCHAR(3)     NOT NULL,
    reference         VARCHAR(140),
    status            VARCHAR(10)    NOT NULL,
    rejection_code    VARCHAR(40),
    hold_id           UUID,
    created_at        TIMESTAMPTZ    NOT NULL
);
CREATE INDEX idx_payment_owner_created ON payment (owner_id, created_at DESC, id DESC);

-- Idempotencia de la API: la misma Idempotency-Key con el mismo cuerpo devuelve el mismo pago;
-- con otro cuerpo se responde 409.
CREATE TABLE idempotency_key (
    key          UUID PRIMARY KEY,
    owner_id     UUID        NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    payment_id   UUID        NOT NULL REFERENCES payment (id),
    created_at   TIMESTAMPTZ NOT NULL
);

-- Outbox transaccional: el evento se escribe en la misma transacción que el cambio de estado.
-- Debezium lee el WAL de PostgreSQL y lo publica en Kafka. La fila se borra al instante
-- (insert + delete en la misma transacción), así la tabla no crece; el WAL conserva el evento.
CREATE TABLE outbox (
    id            UUID PRIMARY KEY,
    aggregatetype VARCHAR(50) NOT NULL,
    aggregateid   VARCHAR(64) NOT NULL,
    type          VARCHAR(100) NOT NULL,
    payload       BYTEA       NOT NULL
);
