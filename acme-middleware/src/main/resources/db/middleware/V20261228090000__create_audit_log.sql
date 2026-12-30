create sequence audit_log_seq start with 1 increment by 50;

create table audit_log (
    id bigint not null,
    recordedAt timestamp(6) with time zone not null,
    hash varchar(64),
    action varchar(200) not null,
    actor varchar(200) not null,
    subject varchar(200) not null,
    details text not null,
    primary key (id)
);

create index audit_log_subject_idx on audit_log (subject);
