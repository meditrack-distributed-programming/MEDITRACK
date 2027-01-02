-- The physician who sent the referral, so the alert can warn them. Rows kept before this version have
-- none (null); every new event fills it.
ALTER TABLE referral_tracking ADD COLUMN physician_subject VARCHAR(128);

-- The alerts of the referrals that waited too long in one stage, and whether they were sent: a small
-- outbox. It keeps no clinical data.
CREATE TABLE deadline_alerts (
    -- The id of the DeadlineExceeded event; a copy sent again carries the same id
    event_id                UUID        PRIMARY KEY,
    referral_id             UUID        NOT NULL,
    version                 INTEGER     NOT NULL CHECK (version >= 1),
    -- Only the stages that wait for the destination facility
    stage                   VARCHAR(16) NOT NULL CHECK (stage IN ('SUBMITTED', 'RECEIVED')),
    waiting_since           TIMESTAMPTZ NOT NULL,
    deadline                TIMESTAMPTZ NOT NULL,
    origin_facility_id      VARCHAR(40) NOT NULL,
    destination_facility_id VARCHAR(40) NOT NULL,
    physician_subject       VARCHAR(128),
    correlation_id          VARCHAR(64),
    raised_at               TIMESTAMPTZ NOT NULL,
    -- A replica booked it until this time to send it; null = free
    claimed_until           TIMESTAMPTZ,
    -- When the broker took it; null = still pending
    published_at            TIMESTAMPTZ,
    -- Once per referral, version and stage, however many checks or replicas run
    CONSTRAINT deadline_alerts_once UNIQUE (referral_id, version, stage)
);

-- The send step looks for the pending alerts, the oldest first
CREATE INDEX deadline_alerts_pending_idx ON deadline_alerts (raised_at) WHERE published_at IS NULL;
