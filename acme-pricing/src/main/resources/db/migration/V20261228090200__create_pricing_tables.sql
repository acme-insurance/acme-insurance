create sequence loss_seq start with 1 increment by 50;
create sequence risk_seq start with 1 increment by 50;

create table loss (
    id bigint not null,
    amount numeric(19,2) not null,
    currency varchar(3) not null,
    approvedAt timestamp(6) with time zone not null,
    claimId uuid not null,
    customerId varchar(255) not null,
    incidentType varchar(255) check (incidentType in ('HAIL')),
    outbox_id varchar(255) not null unique,
    policyNumber varchar(255) not null,
    region varchar(255),
    primary key (id)
);

create table risk (
    id bigint not null,
    assessedAt timestamp(6) with time zone not null,
    claim_id uuid not null unique,
    rationale varchar(2000) not null,
    level varchar(255) not null check (level in ('LOW', 'MEDIUM', 'HIGH')),
    policyNumber varchar(255) not null,
    primary key (id)
);
