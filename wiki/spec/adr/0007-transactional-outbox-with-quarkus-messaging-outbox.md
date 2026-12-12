# 7. Transactional outbox with quarkus-messaging-outbox

Status: accepted

## Context

Claims writes `ClaimApproved` (and soon `ClaimRejected`) to an outbox table in the transaction of the decision, through the `org.acme.outbox` middleware. Nothing publishes those rows: they never reach Kafka, so Payments and CRM cannot react. Writing a relay by hand means polling, retries, ordering, leases for several instances and an id for consumers to deduplicate on.

The Quarkiverse extension quarkus-messaging-outbox provides `OutboxEmitter<T>`: it stores the message in the caller's JTA transaction and relays it to the channel's connector after commit, with at-least-once delivery. It targets Quarkus 4.0.1. It is experimental (0.2.0, November 2026).

## Decision

- Events to other applications are sent with `OutboxEmitter<T>` from quarkus-messaging-outbox, with the Hibernate ORM store and the Kafka connector. The `org.acme.outbox` middleware is removed.
- Application code calls only the blocking `sendAndAwait` variants, inside the business transaction, from a virtual thread or a worker thread, never from the event loop. The `Uni` methods are not used.
- Application logic injects `OutboxEmitter<T>` directly, as it would a Messaging `Emitter`: no project interface in front of it.
- One channel per event type. The Kafka key is the claim id, with `outbox.ordering=key`.
- The relay polls the table. The Debezium record source is a later step (approach B), once it is no longer experimental.
- Delivery is at least once. Consumers deduplicate on the `outbox-id` Kafka header.
- The version is pinned. Leaving the extension means restoring a table and writing a relay; the business code is one call per event.

## Consequences

- Events reach Kafka without project code for the relay, retries or ordering.
- acme-claims depends on Kafka at runtime; Dev Services start it in dev mode and tests.
- Tests check events on Kafka, not in a table: sent rows are deleted.
- The extension's API is new: agents need the rule on `sendAndAwait` in AGENTS.md.
- An experimental dependency can change its API between versions.
