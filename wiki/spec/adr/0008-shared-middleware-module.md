# 8. A shared middleware module

Status: accepted

## Context

Pricing and CRM will run agents. Each agent call must be in an audit log with its prompt version, as in Claims. The components that do this, `org.acme.audit` and `org.acme.promptversion`, live inside `acme-claims`. Applications may depend only on `acme-api`, so Pricing and CRM would have to copy them. ADR 0003 expected middleware to move out of the applications one day.

## Decision

- A Maven module, `acme-middleware`, holds the middleware components that more than one application uses. It starts with the audit log and the prompt versions.
- Applications may depend on `acme-api`, `acme-middleware` and `acme-identity`, and never on each other.
- `acme-middleware` depends on no other Acme module than `acme-identity` (ADR 0019), and holds no insurance logic: no claim, policy, offer or tariff type.
- Each application keeps its own database. The audit log tables of Claims, Pricing and CRM are separate.
- A component moves to `acme-middleware` when a second application needs it, not before.

## Consequences

- Pricing and CRM record agent calls the same way as Claims, without copying code.
- A change in `acme-middleware` rebuilds and retests every application.
- The audit trail of a claim does not include what Pricing and CRM did. Answering the regulator across applications needs a later decision (audit records as events).
- The middleware can later move to a separate layer without a change to the applications, as ADR 0003 intends.
