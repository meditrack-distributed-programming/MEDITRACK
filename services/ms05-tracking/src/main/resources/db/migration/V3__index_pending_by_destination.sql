-- The list of a receiving coordinator (SRS FR-028) looks for the referrals of one destination
-- facility in the stages that wait for it, the oldest first
CREATE INDEX referral_tracking_destination_idx
    ON referral_tracking (destination_facility_id, stage, waiting_since);
