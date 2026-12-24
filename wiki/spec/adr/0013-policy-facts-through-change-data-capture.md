# 13. Policy facts through change data capture

Status: accepted

## Context

Steps 3 and 5 of Marie's flow need fresh facts from another domain: the coverage of her policy from Policy admin, and her other contracts and years as a customer. The founding document's approach B gets them with Debezium on the Policy database: Claims reads a local view kept up to date from the changes, instead of calling Policy on every claim (20,000 lookups after a hailstorm) or reading its tables behind its back.

Today Policy is an in-process fake inside each application that needs it (ADR 0005). The fake shows the contract, but not freshness, not lag, and not what happens when Policy is down.

## Decision

- Policy becomes a database of its own, `acme_policy`, in the PostgreSQL of the Compose stack and of Dev Services. It holds policies, coverages and customers, seeded with the data of today's fake. No Policy application is written: in the story, Policy admin is a legacy system that Acme does not change.
- Debezium Server (chosen over Kafka Connect: one container, no connector cluster to run), in Compose, captures the changes of those tables into Kafka topics, one per table. The PostgreSQL logical replication slot is the only access to the Policy database. Topic names and payloads are a contract under `acme-api`, like events.
- Health data never leaves the Policy database. The policy table keeps `medical_notes`, as the legacy system does, but Debezium excludes that column from capture, so no topic, read view or prompt can hold it. A test checks the records of the policy topic.
- Claims (and any application that needs Policy facts) consumes those topics into its own read tables, with the same acknowledgment, dead-letter and duplicate rules as other consumers. `PolicyService` reads those tables. Its interface does not change.
- A view that lags is visible: each read table stores the source position (LSN) and time of its last change, and `GET /policies/freshness` reports the lag per table.
- The fake of ADR 0005 stays for tests that do not need Kafka. Tests of the view use Dev Services for PostgreSQL and Kafka, and Debezium through Testcontainers.

## Consequences

- The demo can show a coverage change in Policy reaching Claims within seconds, and claims still assessed while Policy is down.
- Two more pieces to run: the Policy database and Debezium Server. Compose gets slower to start.
- A change in the Policy schema can break the consumers. The topic contract and a test of it guard that.
- The view can be stale. A coverage check reads the view and records its freshness with the coverage rationale, so a decision can be explained with the facts it was taken on.
- CRM facts (step 5) stay in the fake until this works for Policy.
