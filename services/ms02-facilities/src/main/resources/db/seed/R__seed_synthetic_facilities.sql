-- Synthetic facilities for development, tests and the demo. Loaded only when the Flyway locations
-- include classpath:db/seed, the same switch that MS-01 uses for its synthetic accounts.
-- The ids are the facility_id values of the MS-01 accounts. center-a and hospital-b share a
-- network (a referral between them is INTERNAL); hospital-c and clinic-d belong to another one
-- (a referral from center-a to them is EXTERNAL and needs an authorization code).
-- Existing rows are left alone, so a change made through the API survives a restart.

INSERT INTO facilities (id, name, network_id, care_level, traumatology_enabled, active) VALUES
    ('center-a',   'Health Center A', 'network-north', 'PRIMARY',   false, true),
    ('hospital-b', 'Hospital B',      'network-north', 'SECONDARY', true,  true),
    ('hospital-c', 'Hospital C',      'network-south', 'TERTIARY',  true,  true),
    ('clinic-d',   'Clinic D',        'network-south', 'PRIMARY',   false, true)
ON CONFLICT (id) DO NOTHING;
