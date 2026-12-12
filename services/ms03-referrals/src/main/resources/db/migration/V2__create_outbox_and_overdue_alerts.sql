-- Messages that leave MS-03 and the alerts of referrals that nobody received in time.

-- Transactional outbox: an event is stored in the same transaction as the change that caused it, and
-- a relay publishes it to Kafka afterwards. Delivery is at least once, so a consumer ignores an
-- event_id it already handled.
CREATE TABLE outbox_events (
    -- The event_id of the message
    id              uuid         PRIMARY KEY,
    -- Order of creation: the relay publishes the oldest first, so the events of a referral keep their order
    sequence_no     bigint       GENERATED ALWAYS AS IDENTITY UNIQUE,
    -- Id of the referral; it is also the Kafka key
    aggregate_id    uuid         NOT NULL,
    event_type      varchar(24)  NOT NULL,
    -- Version of the referral when the event happened
    version         integer      NOT NULL,
    correlation_id  varchar(64)  NOT NULL,
    -- The whole message, as it is published
    payload         jsonb        NOT NULL,
    created_at      timestamptz  NOT NULL DEFAULT now(),
    -- Null until Kafka confirms the message
    published_at    timestamptz,
    attempts        integer      NOT NULL DEFAULT 0,
    next_attempt_at timestamptz  NOT NULL DEFAULT now(),
    -- Why the last attempt failed; never the payload
    last_error      varchar(300),
    CONSTRAINT outbox_type_known CHECK (event_type IN (
        'ReferralSubmitted', 'ReferralReceived', 'ReferralAccepted', 'ReferralReturned',
        'ReferralResubmitted', 'ReferralClosed', 'ReceiptOverdue')),
    CONSTRAINT outbox_version_positive CHECK (version >= 1),
    CONSTRAINT outbox_correlation_valid CHECK (correlation_id ~ '^[A-Za-z0-9-]{1,64}$'),
    CONSTRAINT outbox_payload_is_object CHECK (jsonb_typeof(payload) = 'object'),
    CONSTRAINT outbox_attempts_not_negative CHECK (attempts >= 0)
);

-- The relay only reads what is still waiting
CREATE INDEX outbox_pending_idx ON outbox_events (next_attempt_at, sequence_no) WHERE published_at IS NULL;
CREATE INDEX outbox_aggregate_idx ON outbox_events (aggregate_id, sequence_no);

-- A referral that nobody received in time raises one alert per version. A resubmission starts a new
-- deadline, so it can raise a new one; the same version never raises two.
CREATE TABLE overdue_alerts (
    referral_id      uuid        NOT NULL REFERENCES referrals (id),
    version          integer     NOT NULL,
    receipt_deadline timestamptz NOT NULL,
    hours_overdue    integer     NOT NULL,
    raised_at        timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (referral_id, version),
    CONSTRAINT alerts_version_positive CHECK (version >= 1),
    CONSTRAINT alerts_hours_not_negative CHECK (hours_overdue >= 0)
);
