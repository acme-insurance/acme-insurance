-- A shed offer is stored as DEFERRED, with its typed facts and no text yet (ADR 0018).
alter table hail_offer alter column text drop not null;
alter table hail_offer alter column rationale drop not null;
alter table hail_offer add column productType varchar(255);
alter table hail_offer add column yearsAsCustomer integer;
alter table hail_offer add column monthsBeforeRenewal integer;
alter table hail_offer drop constraint hail_offer_status_check;
alter table hail_offer add constraint hail_offer_status_check
    check (status in ('PROPOSED', 'APPROVED', 'REJECTED', 'DEFERRED'));
