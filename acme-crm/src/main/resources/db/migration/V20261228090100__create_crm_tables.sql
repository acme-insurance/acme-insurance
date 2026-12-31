create sequence hail_offer_seq start with 1 increment by 50;
create sequence interaction_seq start with 1 increment by 50;
create sequence retention_task_seq start with 1 increment by 50;

create table hail_offer (
    id bigint not null,
    createdAt timestamp(6) with time zone not null,
    decidedAt timestamp(6) with time zone,
    claimId uuid not null unique,
    decidedBy varchar(200),
    decisionReason varchar(2000),
    rationale varchar(4000) not null,
    text varchar(4000) not null,
    customerId varchar(255) not null,
    policyNumber varchar(255) not null,
    status varchar(255) not null check (status in ('PROPOSED', 'APPROVED', 'REJECTED')),
    primary key (id)
);

create table interaction (
    id bigint not null,
    decidedAt timestamp(6) with time zone not null,
    claimId uuid not null,
    customerId varchar(255) not null,
    outboxId varchar(255) not null unique,
    outcome varchar(255) not null check (outcome in ('APPROVED', 'REJECTED')),
    policyNumber varchar(255) not null,
    primary key (id)
);

create table retention_task (
    id bigint not null,
    createdAt timestamp(6) with time zone not null,
    claimId uuid not null unique,
    customerId varchar(255) not null,
    reason varchar(255) not null,
    status varchar(255) not null check (status in ('OPEN', 'CLOSED')),
    primary key (id)
);
