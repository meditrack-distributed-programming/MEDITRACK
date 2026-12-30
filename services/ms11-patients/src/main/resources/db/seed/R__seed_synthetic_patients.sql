-- Synthetic patients for development, tests and the demo. Loaded only when the Flyway locations
-- include classpath:db/seed, the same switch that MS-02 uses for its synthetic facilities.
-- Each row matches a patient of deploy/samba-ad/scripts/users.csv: same names and the patient_id
-- written in employeeNumber. patient04 is disabled in the directory, so its profile is INACTIVE.
-- The identity cards start with 99, a province that does not exist, so no real person has them.
-- The e-mail addresses use example.org, a domain reserved for documentation.
-- Existing rows are left alone, so a change made through the API survives a restart.

INSERT INTO patients (patient_id, national_id, given_names, surnames, birth_date, sex, phone, email,
                      address, home_facility_id, status) VALUES
    ('PAT-SYN-0001', '9900000001', 'Daniela', 'Guerrero',  '1990-03-14', 'FEMALE', '0990000001',
     'patient01@example.org', 'Synthetic street 1, Quito', 'center-a', 'ACTIVE'),
    ('PAT-SYN-0002', '9900000002', 'Miguel',  'Zambrano',  '1985-07-02', 'MALE',   '0990000002',
     'patient02@example.org', 'Synthetic street 2, Quito', 'center-a', 'ACTIVE'),
    ('PAT-SYN-0003', '9900000003', 'Camila',  'Rosero',    '2001-11-23', 'FEMALE', '0990000003',
     'patient03@example.org', 'Synthetic street 3, Quito', 'clinic-d', 'ACTIVE'),
    ('PAT-SYN-0004', '9900000004', 'Esteban', 'Maldonado', '1978-05-30', 'MALE',   '0990000004',
     'patient04@example.org', 'Synthetic street 4, Quito', 'center-a', 'INACTIVE')
ON CONFLICT (patient_id) DO NOTHING;
