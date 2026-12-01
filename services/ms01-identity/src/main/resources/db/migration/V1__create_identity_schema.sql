-- Application accounts and assignments of MediTrack.
-- Active Directory is the only password authority: no credential is stored here.

CREATE TABLE app_accounts (
    id             uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    -- Empty until the first sign-in, when the directory reports the identifier of the account
    ad_object_guid uuid         UNIQUE,
    username       varchar(104) NOT NULL UNIQUE,
    status         varchar(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    -- The directory ignores the case of user names, so they are stored in lowercase
    CONSTRAINT app_accounts_username_valid CHECK (username <> '' AND username = lower(username)),
    CONSTRAINT app_accounts_status_known CHECK (status IN ('ACTIVE', 'DISABLED'))
);

CREATE TABLE role_assignments (
    account_id uuid         NOT NULL REFERENCES app_accounts (id) ON DELETE CASCADE,
    role       varchar(32)  NOT NULL,
    changed_by varchar(104) NOT NULL,
    changed_at timestamptz  NOT NULL DEFAULT now(),
    PRIMARY KEY (account_id, role),
    CONSTRAINT role_assignments_role_known CHECK (role IN (
        'ORIGINATING_PHYSICIAN',
        'ORIGINATING_COORDINATOR',
        'RECEIVING_COORDINATOR',
        'PATIENT',
        'SUPERVISOR',
        'ADMIN'
    ))
);

CREATE INDEX role_assignments_role_idx ON role_assignments (role);

-- One facility per account. The facility catalog belongs to MS-02, so only its identifier is kept
CREATE TABLE facility_scopes (
    account_id  uuid         PRIMARY KEY REFERENCES app_accounts (id) ON DELETE CASCADE,
    facility_id varchar(40)  NOT NULL,
    changed_by  varchar(104) NOT NULL,
    changed_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT facility_scopes_facility_present CHECK (facility_id <> '')
);

CREATE INDEX facility_scopes_facility_idx ON facility_scopes (facility_id);

-- Links a patient account with exactly one synthetic patient
CREATE TABLE patient_links (
    account_id uuid         PRIMARY KEY REFERENCES app_accounts (id) ON DELETE CASCADE,
    patient_id varchar(40)  NOT NULL UNIQUE,
    changed_by varchar(104) NOT NULL,
    changed_at timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT patient_links_patient_present CHECK (patient_id <> '')
);
