-- Schema of the Policy database, the legacy Policy admin of the story. Debezium captures these tables (ADR 0013).
CREATE DATABASE acme_policy;
\connect acme_policy

CREATE TABLE customers (
    id             VARCHAR(20) PRIMARY KEY,
    first_name     VARCHAR(100) NOT NULL,
    last_name      VARCHAR(100) NOT NULL,
    customer_since DATE NOT NULL
);

-- medical_notes is health data. Debezium must exclude it from capture.
CREATE TABLE policies (
    number        VARCHAR(30) PRIMARY KEY,
    customer_id   VARCHAR(20) NOT NULL REFERENCES customers (id),
    type          VARCHAR(10) NOT NULL,
    region        VARCHAR(10) NOT NULL,
    start_date    DATE NOT NULL,
    end_date      DATE NOT NULL,
    deductible    INTEGER NOT NULL,
    "limit"       INTEGER NOT NULL,
    medical_notes TEXT
);

CREATE TABLE coverages (
    policy_number VARCHAR(30) NOT NULL REFERENCES policies (number),
    name          VARCHAR(30) NOT NULL,
    since         DATE NOT NULL,
    PRIMARY KEY (policy_number, name)
);
