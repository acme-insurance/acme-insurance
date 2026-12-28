-- Claims and audit log tables as they were before the indexes, with one row each.
create table claim (
    id uuid not null primary key,
    version bigint not null,
    status varchar(255) not null,
    policynumber varchar(50) not null,
    incidenttype varchar(255) not null,
    incidentdate date not null,
    description varchar(2000) not null,
    registeredat timestamp with time zone not null,
    assessmentattempts integer not null,
    garagename varchar(200),
    decisionoutcome varchar(20),
    decisionamount numeric(38,2),
    decisionadjuster varchar(200),
    decisionrationale varchar(2000),
    decidedat timestamp with time zone,
    fraudlevel varchar(20),
    proposaljson varchar(20000),
    reserveamount numeric(38,2),
    assessingsince timestamp with time zone,
    nextattemptat timestamp with time zone,
    failurestep varchar(100),
    failurereason varchar(1000)
);
create table audit_log (
    id bigint not null primary key,
    subject varchar(200) not null,
    actor varchar(200) not null,
    action varchar(200) not null,
    details text not null,
    recordedat timestamp with time zone not null,
    hash varchar(64)
);
create sequence audit_log_SEQ start with 1 increment by 50;
insert into claim (id, version, status, policynumber, incidenttype, incidentdate, description, registeredat, assessmentattempts)
values ('00000000-0000-0000-0000-000000000001', 0, 'REGISTERED', 'P-1', 'HAIL', '2026-01-01', 'Legacy claim', now(), 0);
insert into audit_log (id, subject, actor, action, details, recordedat)
values (1, 'claim-legacy', 'FraudAgent', 'fraud', '{"legacy":true}', now());
