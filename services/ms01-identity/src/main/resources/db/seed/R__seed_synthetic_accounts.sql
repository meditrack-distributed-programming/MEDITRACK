-- Synthetic data only. The user names match deploy/samba-ad/scripts/users.csv.
-- mtadmin04 exists in the directory but is left out on purpose: without an assignment it cannot
-- obtain a token.
-- Only accounts that do not exist yet receive assignments, so running this again never undoes a
-- change.
WITH seed (username, role, facility_id, patient_id) AS (
    VALUES
        ('physician01',  'ORIGINATING_PHYSICIAN',   'center-a',   NULL),
        ('physician02',  'ORIGINATING_PHYSICIAN',   'center-a',   NULL),
        ('physician03',  'ORIGINATING_PHYSICIAN',   'center-a',   NULL),
        ('physician04',  'ORIGINATING_PHYSICIAN',   'center-a',   NULL),
        ('origcoord01',  'ORIGINATING_COORDINATOR', 'center-a',   NULL),
        ('origcoord02',  'ORIGINATING_COORDINATOR', 'center-a',   NULL),
        ('origcoord03',  'ORIGINATING_COORDINATOR', 'center-a',   NULL),
        ('origcoord04',  'ORIGINATING_COORDINATOR', 'center-a',   NULL),
        ('recvcoord01',  'RECEIVING_COORDINATOR',   'hospital-b', NULL),
        ('recvcoord02',  'RECEIVING_COORDINATOR',   'hospital-b', NULL),
        ('recvcoord03',  'RECEIVING_COORDINATOR',   'hospital-c', NULL),
        ('recvcoord04',  'RECEIVING_COORDINATOR',   'hospital-c', NULL),
        ('patient01',    'PATIENT',                 NULL,         'PAT-SYN-0001'),
        ('patient02',    'PATIENT',                 NULL,         'PAT-SYN-0002'),
        ('patient03',    'PATIENT',                 NULL,         'PAT-SYN-0003'),
        ('patient04',    'PATIENT',                 NULL,         'PAT-SYN-0004'),
        ('supervisor01', 'SUPERVISOR',              'center-a',   NULL),
        ('supervisor02', 'SUPERVISOR',              'hospital-b', NULL),
        ('supervisor03', 'SUPERVISOR',              'hospital-c', NULL),
        ('supervisor04', 'SUPERVISOR',              'center-a',   NULL),
        ('mtadmin01',    'ADMIN',                   NULL,         NULL),
        ('mtadmin02',    'ADMIN',                   NULL,         NULL),
        ('mtadmin03',    'ADMIN',                   NULL,         NULL)
),
created AS (
    INSERT INTO app_accounts (username)
    SELECT username FROM seed
    ON CONFLICT (username) DO NOTHING
    RETURNING id, username
),
roles AS (
    INSERT INTO role_assignments (account_id, role, changed_by)
    SELECT created.id, seed.role, 'seed' FROM created JOIN seed USING (username)
),
facilities AS (
    INSERT INTO facility_scopes (account_id, facility_id, changed_by)
    SELECT created.id, seed.facility_id, 'seed' FROM created JOIN seed USING (username)
    WHERE seed.facility_id IS NOT NULL
)
INSERT INTO patient_links (account_id, patient_id, changed_by)
SELECT created.id, seed.patient_id, 'seed' FROM created JOIN seed USING (username)
WHERE seed.patient_id IS NOT NULL;
