# 18. Database migrations with Flyway

Status: accepted

## Context

In production, Hibernate changes the tables of Claims, Pricing and CRM when they start (`schema-management.strategy=update`). It adds tables and columns. It never renames or removes a column, and it does not change an existing check constraint. A renamed field or a new value in an enum can therefore break an application that starts on an existing database. Dev mode and tests create the tables from the entities, so no test sees this.

Each application has its own PostgreSQL database (ADR 0004, ADR 0008). Some tables do not come from its own code: `audit_log` comes from `acme-middleware`, and in Claims the outbox and Quarkus Flow extensions add theirs. Those extensions ship entities, but no migration scripts.

Two tools have a Quarkus extension: Flyway and Liquibase.

| | Flyway | Liquibase |
|---|---|---|
| Version in Quarkus 4.0.1 | 13.12.2 | 4.33.0 |
| Licence | Apache 2.0 | Apache 2.0 for 4.x. From 5.0, the Functional Source License, which becomes Apache 2.0 two years after each release |
| A change is | a numbered SQL file | a changeset in XML, YAML, JSON or SQL |
| Several database products | one script per product where the SQL differs | one changelog for all |
| Undo | paid editions only | in the free edition: generated for some changes, written by hand for the others |
| Scripts shared by a module | one version order for all scripts of a database | a changelog includes another one, no shared order |

Acme uses only PostgreSQL, so a changelog that works on several products brings nothing. Undo is not needed: a mistake is fixed by a new migration. Liquibase handles shared scripts better. Its next major version has a licence that is not open source, and Acme is an example that others copy.

## Decision

- Claims, Pricing and CRM manage their tables with Flyway, through `quarkus-flyway`. Migrations are SQL files and run when the application starts.
- Hibernate only checks the tables (`schema-management.strategy=validate`), in dev mode, tests and production. Tests therefore run on the tables that the migrations create.
- The migrations of an application are in its `db/migration` folder. The migrations of `audit_log` are in `db/middleware` in `acme-middleware`, and each application lists both locations.
- A version is a UTC timestamp, for example `V20261228090000__create_audit_log.sql`, and `out-of-order` is on. Two branches, or an application and the middleware, can then add migrations without agreeing on a number.
- A merged migration never changes. A correction is a new migration.
- The first migration of each application creates all its tables, those of the outbox and Quarkus Flow included. An upgrade of one of these extensions comes with a migration when its entities change.
- Databases created before this decision are not migrated. Their Compose volumes are deleted once.
- The Policy database is not concerned. It stands for a legacy system and keeps its `policy-db/` scripts (ADR 0013).

## Consequences

- An upgrade keeps the data, and a rename is possible.
- A change to an entity needs a migration in the same pull request. Without it, the application does not start and its tests fail.
- `validate` checks tables and columns, not check constraints or indexes. A new enum value without its migration is found only by a test that stores that value.
- Migrations can run in a different order on two databases. Two migrations that touch the same table must not depend on an order that their timestamps do not give.
- The team maintains the tables of two extensions that are still young.
- Moving to Liquibase later means a new changelog that starts from the existing tables. The Java code does not change.
