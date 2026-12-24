-- Seed of the Policy database: the data of sample/customers.json and sample/policies.json in acme-claims.
-- PostgreSQL runs this file once, when its data directory is empty.
\connect acme_policy

INSERT INTO customers (id, first_name, last_name, customer_since) VALUES
    ('C-1001', 'Marie', 'Laurent', '2014-03-01');

INSERT INTO policies (number, customer_id, type, region, start_date, end_date, deductible, "limit", medical_notes) VALUES
    ('CAR-2024-0042', 'C-1001', 'CAR', 'FR-69', '2024-05-01', '2027-04-30', 300, 18000, NULL),
    ('HOME-2019-0117', 'C-1001', 'HOME', 'FR-69', '2019-06-01', '2027-05-31', 500, 350000, NULL),
    ('LIFE-2016-0008', 'C-1001', 'LIFE', 'FR-69', '2016-09-01', '2046-08-31', 0, 200000,
     'TEST DATA: treated hypertension, non-smoker');

INSERT INTO coverages (policy_number, name, since) VALUES
    ('CAR-2024-0042', 'THIRD_PARTY', '2024-05-01'),
    ('CAR-2024-0042', 'COMPREHENSIVE', '2026-10-30'),
    ('HOME-2019-0117', 'FIRE', '2019-06-01'),
    ('HOME-2019-0117', 'WATER_DAMAGE', '2019-06-01'),
    ('HOME-2019-0117', 'STORM', '2019-06-01'),
    ('LIFE-2016-0008', 'DEATH', '2016-09-01');
