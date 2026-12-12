-- Catalog of the healthcare facilities that take part in a referral.
-- A facility is never deleted: it is deactivated, so old referrals keep showing its name.

CREATE TABLE facilities (
    -- Same value as the facility_id claim of the MS-01 tokens, for example hospital-b
    id                   varchar(40)  PRIMARY KEY,
    name                 varchar(120) NOT NULL,
    -- Two facilities with the same network belong to the same network (INTERNAL referral)
    network_id           varchar(40)  NOT NULL,
    care_level           varchar(16)  NOT NULL,
    traumatology_enabled boolean      NOT NULL,
    active               boolean      NOT NULL DEFAULT true,
    created_at           timestamptz  NOT NULL DEFAULT now(),
    updated_at           timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT facilities_id_valid CHECK (id ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND length(id) >= 3),
    CONSTRAINT facilities_name_not_blank CHECK (btrim(name) <> ''),
    CONSTRAINT facilities_network_not_blank CHECK (btrim(network_id) <> ''),
    CONSTRAINT facilities_care_level_known CHECK (care_level IN ('PRIMARY', 'SECONDARY', 'TERTIARY'))
);

-- The list is filtered by active, by traumatology and by network, and sorted by name
CREATE INDEX facilities_list_idx ON facilities (active, name);
CREATE INDEX facilities_network_idx ON facilities (network_id);
