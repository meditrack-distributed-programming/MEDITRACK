-- The registration Saga (US-63) creates the profile of the patient in MS-11 with this id. MS-01
-- keeps it so the cleanup of an expired registration can remove that profile too.
-- Empty for the registrations made before the Saga: they have no profile in MS-11.
ALTER TABLE email_verifications ADD COLUMN patient_id varchar(40);
ALTER TABLE email_verifications ADD CONSTRAINT email_verifications_patient_id_valid
    CHECK (patient_id ~ '^PAT-REG-[0-9A-F]{10}$');

-- The cleanup looks for the registrations that expired without being verified
CREATE INDEX email_verifications_unverified_idx ON email_verifications (expires_at)
    WHERE verified_at IS NULL;
