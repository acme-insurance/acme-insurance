# 17. A hash-chained audit log

Status: accepted

## Context

The audit log answers the regulator. The code can only append entries, but nothing shows whether a row was changed or removed in the database.

## Decision

- Each entry holds a SHA-256 hash of its own fields and of the hash of the previous entry of the same subject. The first entry of a subject starts its chain.
- Two writes for the same subject are ordered by a lock held until the end of the transaction. Writes for different subjects do not wait for each other.
- `AuditLog` gets a check of the chain of a subject. It returns the first entry that does not match, or none.

## Consequences

- A changed, inserted or removed entry inside a chain is detected.
- Removing the last entries of a chain, or a whole chain, is not detected. Neither is a full rewrite by someone who can compute the hashes. Both need a copy outside the database, which is a later decision.
- The application still owns the table. Taking away its right to change rows needs a separate database owner.
- Entries recorded before this change have no hash and are reported as unchecked.
