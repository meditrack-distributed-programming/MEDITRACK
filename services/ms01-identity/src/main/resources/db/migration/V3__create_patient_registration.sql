-- Patient self-registration (US-31): accounts wait for the verification of their email address,
-- and the events that drive the n8n automation are kept in a transactional outbox.

ALTER TABLE app_accounts DROP CONSTRAINT app_accounts_status_known;
ALTER TABLE app_accounts ADD CONSTRAINT app_accounts_status_known
    CHECK (status IN ('ACTIVE', 'DISABLED', 'PENDING'));

CREATE TABLE email_verifications (
    account_id  uuid         PRIMARY KEY REFERENCES app_accounts (id) ON DELETE CASCADE,
    email       varchar(254) NOT NULL,
    -- SHA-256 of the token of the link; the token itself is never stored
    token_hash  char(64)     NOT NULL UNIQUE,
    expires_at  timestamptz  NOT NULL,
    verified_at timestamptz,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT email_verifications_hash_hex CHECK (token_hash ~ '^[0-9a-f]{64}$'),
    CONSTRAINT email_verifications_email_present CHECK (position('@' IN email) > 1)
);

-- Transactional Outbox: written in the same transaction as the change, delivered by the relay
CREATE TABLE outbox_events (
    id              uuid         PRIMARY KEY,
    event_type      varchar(64)  NOT NULL,
    aggregate_id    uuid         NOT NULL,
    payload         jsonb        NOT NULL,
    status          varchar(16)  NOT NULL DEFAULT 'PENDING',
    attempts        integer      NOT NULL DEFAULT 0,
    next_attempt_at timestamptz  NOT NULL DEFAULT now(),
    last_error      varchar(200),
    created_at      timestamptz  NOT NULL DEFAULT now(),
    published_at    timestamptz,
    CONSTRAINT outbox_events_status_known CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED')),
    CONSTRAINT outbox_events_attempts_positive CHECK (attempts >= 0)
);

-- The relay reads only the pending events that are due
CREATE INDEX outbox_events_due_idx ON outbox_events (next_attempt_at) WHERE status = 'PENDING';
