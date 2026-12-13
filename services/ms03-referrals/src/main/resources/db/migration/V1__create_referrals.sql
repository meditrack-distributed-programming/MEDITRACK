-- Referrals of patients between healthcare facilities, and the timeline of each one.
-- The database repeats the rules of the contract, so no client and no bug can store what the
-- API would refuse. A referral is never deleted and its history is never changed.

CREATE TABLE referrals (
    id                      uuid         PRIMARY KEY,
    -- Synthetic patient id, for example PAT-SYN-0001
    patient_id              varchar(12)  NOT NULL,
    -- Same values as the facility_id claim of the MS-01 tokens and the ids of MS-02
    origin_facility_id      varchar(40)  NOT NULL,
    destination_facility_id varchar(40)  NOT NULL,
    referral_type           varchar(8)   NOT NULL,
    authorization_code      varchar(20),
    summary                 varchar(500) NOT NULL,
    status                  varchar(10)  NOT NULL,
    -- Business version: starts at 1 and grows by one at each resubmission
    version                 integer      NOT NULL,
    -- The physician who sent the referral: the recipient of its notices
    physician_subject       varchar(120) NOT NULL,
    -- Moment of the last submission, first or resubmission: the receipt deadline counts from it
    submitted_at            timestamptz  NOT NULL,
    updated_at              timestamptz  NOT NULL,
    -- Optimistic locking: an update only succeeds if nobody changed the row since it was read
    lock_version            bigint       NOT NULL DEFAULT 0,
    CONSTRAINT referrals_patient_valid CHECK (patient_id ~ '^PAT-[A-Z]{3}-[0-9]{4}$'),
    CONSTRAINT referrals_origin_valid CHECK (
        origin_facility_id ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(origin_facility_id) >= 3),
    CONSTRAINT referrals_destination_valid CHECK (
        destination_facility_id ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(destination_facility_id) >= 3),
    CONSTRAINT referrals_destination_differs CHECK (destination_facility_id <> origin_facility_id),
    CONSTRAINT referrals_type_known CHECK (referral_type IN ('INTERNAL', 'EXTERNAL')),
    CONSTRAINT referrals_code_valid CHECK (
        authorization_code IS NULL OR authorization_code ~ '^[A-Z0-9-]{6,20}$'),
    CONSTRAINT referrals_external_needs_code CHECK (
        referral_type <> 'EXTERNAL' OR authorization_code IS NOT NULL),
    CONSTRAINT referrals_summary_not_blank CHECK (btrim(summary) <> ''),
    CONSTRAINT referrals_status_known CHECK (
        status IN ('SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'CLOSED')),
    CONSTRAINT referrals_version_positive CHECK (version >= 1),
    CONSTRAINT referrals_subject_not_blank CHECK (btrim(physician_subject) <> '')
);

-- Lists of one facility by status: what a physician sent and what a coordinator has to attend
CREATE INDEX referrals_origin_idx ON referrals (origin_facility_id, status, updated_at DESC);
CREATE INDEX referrals_destination_idx ON referrals (destination_facility_id, status, updated_at DESC);
CREATE INDEX referrals_patient_idx ON referrals (patient_id, updated_at DESC);
-- The overdue detector only looks at referrals nobody has received yet
CREATE INDEX referrals_waiting_idx ON referrals (submitted_at) WHERE status = 'SUBMITTED';

-- One row per step of the life of a referral, oldest first
CREATE TABLE referral_history (
    referral_id   uuid         NOT NULL REFERENCES referrals (id),
    -- Position in the timeline, starting at 0
    seq           integer      NOT NULL,
    action        varchar(12)  NOT NULL,
    -- Null only for the first submission
    from_status   varchar(10),
    to_status     varchar(10)  NOT NULL,
    version       integer      NOT NULL,
    actor_subject varchar(120) NOT NULL,
    actor_role    varchar(24)  NOT NULL,
    facility_id   varchar(40)  NOT NULL,
    -- Why the referral was returned; null for every other action
    reason        varchar(500),
    occurred_at   timestamptz  NOT NULL,
    PRIMARY KEY (referral_id, seq),
    CONSTRAINT history_seq_not_negative CHECK (seq >= 0),
    CONSTRAINT history_action_known CHECK (
        action IN ('SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'RESUBMITTED', 'CLOSED')),
    CONSTRAINT history_from_known CHECK (
        from_status IS NULL OR from_status IN ('SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'CLOSED')),
    CONSTRAINT history_to_known CHECK (
        to_status IN ('SUBMITTED', 'RECEIVED', 'ACCEPTED', 'RETURNED', 'CLOSED')),
    CONSTRAINT history_role_known CHECK (
        actor_role IN ('ORIGINATING_PHYSICIAN', 'ORIGINATING_COORDINATOR', 'RECEIVING_COORDINATOR')),
    CONSTRAINT history_version_positive CHECK (version >= 1),
    CONSTRAINT history_subject_not_blank CHECK (btrim(actor_subject) <> ''),
    CONSTRAINT history_facility_valid CHECK (facility_id ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    -- Only the first submission has no previous status
    CONSTRAINT history_first_has_no_previous CHECK ((action = 'SUBMITTED') = (from_status IS NULL)),
    -- Only a return carries a reason, and it is never blank
    CONSTRAINT history_reason_only_on_return CHECK (
        (action = 'RETURNED') = (reason IS NOT NULL) AND (reason IS NULL OR btrim(reason) <> ''))
);

-- An entry is never changed or removed: the timeline is the proof of what happened
CREATE FUNCTION referral_history_is_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'The history of a referral cannot be changed or removed';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER referral_history_append_only
    BEFORE UPDATE OR DELETE ON referral_history
    FOR EACH ROW EXECUTE FUNCTION referral_history_is_append_only();
