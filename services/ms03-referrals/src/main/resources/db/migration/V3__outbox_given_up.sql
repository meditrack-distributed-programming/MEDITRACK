-- An event that Kafka did not accept after the last attempt is marked as given up: the relay stops
-- trying, it does not block the later events of the same referral (each event carries the version of
-- the referral, so a consumer can tell that it missed one), and the row stays for an operator to read.
ALTER TABLE outbox_events ADD COLUMN given_up_at timestamptz;

-- The relay only reads what is still waiting
DROP INDEX outbox_pending_idx;
CREATE INDEX outbox_pending_idx ON outbox_events (next_attempt_at, sequence_no)
    WHERE published_at IS NULL AND given_up_at IS NULL;
