# 4. PostgreSQL for persistence, Redis for caching

Status: accepted

## Context

Claims, decisions, their rationale and agent checkpoints must survive restarts: an adjuster may approve a claim days after the agent proposed it. Some data (for example customer views assembled across applications) may be read often and be expensive to rebuild.

## Decision

- PostgreSQL is the datastore, accessed with Hibernate ORM / Panache.
- Redis is used for caching, only where a measured or obvious need exists.
- Dev Services provide both in dev mode and tests; Docker Compose provides them for "prod".

## Consequences

- One relational store keeps transactions simple (a decision and its rationale are saved together).
- Redis is never the source of truth: everything cached can be rebuilt from PostgreSQL or another application.
- Every cache must have a bounded size and an invalidation strategy.
- Tests need Docker or Podman to run.
