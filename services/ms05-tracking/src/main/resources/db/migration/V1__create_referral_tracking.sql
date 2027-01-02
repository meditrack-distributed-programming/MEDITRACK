-- The read model of MS-05 (CQRS): one row per referral with its current stage and since when it
-- waits. MS-03 owns the referral; this table is built only from its events and can be rebuilt by
-- reading the topic again. It keeps no clinical data: no summary, no reason, no patient id.
CREATE TABLE referral_tracking (
    referral_id             UUID        PRIMARY KEY,
    -- The version of the referral; a resubmission raises it by one
    version                 INTEGER     NOT NULL CHECK (version >= 1),
    -- The status of the referral in MS-03
    stage                   VARCHAR(16) NOT NULL
        CHECK (stage IN ('SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'CLOSED')),
    -- When the referral entered this stage (the time of the event in MS-03)
    waiting_since           TIMESTAMPTZ NOT NULL,
    origin_facility_id      VARCHAR(40) NOT NULL,
    destination_facility_id VARCHAR(40) NOT NULL,
    -- The last event applied, to follow it in the logs of MS-03
    last_event_id           UUID        NOT NULL,
    correlation_id          VARCHAR(64),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- The deadline check looks for the referrals of one stage that wait since before a time
CREATE INDEX referral_tracking_waiting_idx ON referral_tracking (stage, waiting_since);
