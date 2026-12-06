# 2. Virtual threads instead of Mutiny

Status: accepted

## Context

Quarkus supports both reactive code (Mutiny) and imperative code. Java 25 virtual threads give the scalability of non-blocking I/O with plain imperative code. Mixing both styles makes the code harder to read, review and test, and agents tend to mix them when no choice is made.

## Decision

Application code is imperative and runs on virtual threads (`@RunOnVirtualThread`). No Mutiny or reactive pipelines in application code. The event loop is never blocked.

## Consequences

- Code is simpler to write, read and test.
- Endpoints, Kafka consumers and agent calls must be explicitly placed on virtual threads.
- Watch for pinning: avoid `synchronized` blocks around blocking calls.
- Reactive APIs used inside Quarkus extensions stay hidden behind their imperative counterparts.
