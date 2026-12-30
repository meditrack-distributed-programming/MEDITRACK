-- Administrative profile of each patient (form 053, section I). No clinical data is kept here.
-- A patient is never deleted: the profile becomes INACTIVE, so old referrals keep showing the name.

CREATE TABLE patients (
    -- Same value as the patient_id claim of the Keycloak token (employeeNumber in the directory),
    -- for example PAT-SYN-0001 for a synthetic patient or PAT-REG-... for a self-registered one
    patient_id       varchar(40)  PRIMARY KEY,
    -- Ecuadorian identity card: ten digits
    national_id      varchar(10)  NOT NULL UNIQUE,
    given_names      varchar(80)  NOT NULL,
    surnames         varchar(80)  NOT NULL,
    birth_date       date         NOT NULL,
    sex              varchar(8)   NOT NULL,
    phone            varchar(15),
    email            varchar(254),
    address          varchar(200),
    -- The facility of MS-02 where the patient is usually seen, for example center-a
    home_facility_id varchar(40)  NOT NULL,
    status           varchar(10)  NOT NULL DEFAULT 'ACTIVE',
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT patients_id_valid CHECK (patient_id ~ '^PAT-[A-Z0-9]+(-[A-Z0-9]+)*$'),
    CONSTRAINT patients_national_id_valid CHECK (national_id ~ '^[0-9]{10}$'),
    CONSTRAINT patients_given_names_not_blank CHECK (btrim(given_names) <> ''),
    CONSTRAINT patients_surnames_not_blank CHECK (btrim(surnames) <> ''),
    CONSTRAINT patients_birth_date_past CHECK (birth_date <= CURRENT_DATE),
    CONSTRAINT patients_sex_known CHECK (sex IN ('FEMALE', 'MALE')),
    CONSTRAINT patients_phone_valid CHECK (phone ~ '^[0-9]{7,15}$'),
    CONSTRAINT patients_email_valid CHECK (email ~ '^[^@[:space:]]+@[^@[:space:]]+$'),
    CONSTRAINT patients_home_facility_not_blank CHECK (btrim(home_facility_id) <> ''),
    CONSTRAINT patients_status_known CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
