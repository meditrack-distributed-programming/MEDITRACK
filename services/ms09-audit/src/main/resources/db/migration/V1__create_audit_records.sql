-- The audit trail of MediTrack: one row for each business event of another service. A row is
-- written once and never changed or removed, so the table only accepts INSERT and SELECT.
-- It keeps who did what, to which resource and when; never clinical data (no summary, no reason,
-- no patient id), only the fields of the event envelope and the actor.
CREATE TABLE audit_records (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    -- event_id of the envelope: the same event read twice (after a restart) is stored once
    source_event_id UUID         NOT NULL UNIQUE,
    source_service  VARCHAR(32)  NOT NULL,
    -- The event type in upper case, for example REFERRAL_SUBMITTED
    action          VARCHAR(64)  NOT NULL,
    resource_type   VARCHAR(32)  NOT NULL,
    resource_id     VARCHAR(64)  NOT NULL,
    -- The subject of the token of the person who acted, or "system" for an automatic event
    actor_subject   VARCHAR(128) NOT NULL,
    actor_role      VARCHAR(64)  NOT NULL,
    -- When it happened in the source service, and when it was written here
    occurred_at     TIMESTAMPTZ  NOT NULL,
    recorded_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    correlation_id  VARCHAR(64)
);

-- The trail is read in chronological order, in full, by resource or by request
CREATE INDEX audit_records_occurred_at_idx ON audit_records (occurred_at, id);
CREATE INDEX audit_records_resource_idx ON audit_records (resource_id, occurred_at);
CREATE INDEX audit_records_correlation_idx ON audit_records (correlation_id, occurred_at);

-- Append-only, enforced by the database and not only by the code: any change is refused
CREATE FUNCTION reject_audit_change() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_records is append-only: % is not allowed', TG_OP;
END;
$$;

CREATE TRIGGER audit_records_no_update_or_delete
    BEFORE UPDATE OR DELETE ON audit_records
    FOR EACH ROW EXECUTE FUNCTION reject_audit_change();

CREATE TRIGGER audit_records_no_truncate
    BEFORE TRUNCATE ON audit_records
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_change();

-- Not even the user of the service keeps the right to change rows
REVOKE UPDATE, DELETE, TRUNCATE ON audit_records FROM PUBLIC;
REVOKE UPDATE, DELETE, TRUNCATE ON audit_records FROM CURRENT_USER;
