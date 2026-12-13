# 10. The payment saga with Quarkus Flow

Status: accepted

## Context

Step 10 of Marie's flow: the bank rejects the transfer because of a wrong IBAN. A transfer cannot be rolled back. The claim goes back to waiting for its payment, someone asks the garage for the right IBAN, and Payments pays again, possibly days later. This is a process across Claims, Payments and a bank, and no transaction can hold it.

The founding document's approach B shows one workflow for this saga. The decision of 2026-12-08 left Quarkus Flow out of iteration 1, which ended at step 8.

Quarkus Flow 2.0.0-CR1 targets Quarkus 4.0.1. It persists the state of a workflow instance, with a JPA provider among others, and resumes interrupted instances when the application starts. It is a release candidate.

## Decision

- A Quarkus Flow workflow, defined with the Java DSL, owns the payment of an approved claim, from the `claim-approved` message to `PAID`.
- When the bank rejects a payment, the workflow sets the claim to `PAYMENT_REJECTED` and waits for a corrected IBAN. With it, the workflow pays again.
- Developers write the compensations. A model never chooses one.
- `ClaimStatus` gains `PAID` and `PAYMENT_REJECTED`.
- Workflow state is persisted with the JPA provider in the database of Claims, and a waiting instance resumes after a restart.
- The workflow lives in `acme-claims`, next to the Payments fake (ADR 0005). It is application logic: it holds Acme's payment rules.
- The version is pinned. Narayana LRA is not used.

## Consequences

- The saga is readable as one definition, which is what the demo shows.
- A restart while a claim waits for its IBAN loses neither the claim nor the payment.
- A release candidate can change its API before its final release. Falling back to plain code means storing the payment status on the claim and resuming on the IBAN request: the business steps stay the same.
- acme-claims gets a workflow engine and its tables.
