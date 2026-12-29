-- MS-01 keeps only the patient registration (US-57). The sign-in, the tokens, the roles and the
-- patient id belong to Keycloak and Active Directory, so the registration needs one table.

-- email_verifications stops depending on app_accounts and keeps the user name itself
ALTER TABLE email_verifications DROP CONSTRAINT email_verifications_account_id_fkey;
ALTER TABLE email_verifications ADD COLUMN username varchar(104);

-- The links already sent keep working. The account takes the objectGUID of its directory account,
-- which Keycloak puts in the sub claim of the tokens, so the notices of n8n reach the patient
UPDATE email_verifications v
SET username = a.username,
    account_id = coalesce(a.ad_object_guid, v.account_id)
FROM app_accounts a
WHERE a.id = v.account_id;

ALTER TABLE email_verifications ALTER COLUMN username SET NOT NULL;
ALTER TABLE email_verifications ADD CONSTRAINT email_verifications_username_key UNIQUE (username);
ALTER TABLE email_verifications ADD CONSTRAINT email_verifications_username_valid
    CHECK (username <> '' AND username = lower(username));

-- Tables of the old sign-in, no longer read or written
DROP TABLE refresh_tokens, service_clients, patient_links, facility_scopes, role_assignments,
    app_accounts;
