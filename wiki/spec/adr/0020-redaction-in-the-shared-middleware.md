# 20. Redaction in the shared middleware

Status: proposed

## Context

Claims hides health terms before a text reaches a model or an audit entry (ADR 0014). The code, `HealthTermRedactor`, sits in the damage package of `acme-claims`, and the estimate package borrows it. Nothing in it is about insurance.

Redaction is one-way: every term becomes `[redacted]`. When a model copies such a text into its answer, the original cannot be put back. A garage called "Garage de l'Hôpital" is stored as "Garage de l'[redacted]".

ADR 0008 moves a component to `acme-middleware` when a second application needs it, not before. Pricing and CRM send only typed facts to their agents, so none needs redaction today.

## Decision

- Redaction moves to `acme-middleware`, in `org.acme.redaction`. This is an exception to the "second application" rule of ADR 0008: the health data rule applies to every agent, so the next application that sends free text to a model must find redaction ready.
- `RedactionService` is the interface. `redact(text)` returns a `RedactedText`. `unredact(text, redactedText)` puts the original words back.
- Each hidden word gets a numbered placeholder, `[redacted-1]`, `[redacted-2]`. One fixed marker cannot be reversed when a text hides two words.
- The original words live only in the `RedactedText` that the caller holds, for the duration of the call. The service keeps no state. The words are never stored, logged, recorded in the audit log or sent to a model.
- The caller restores only the fields that need it, after the call is recorded. The audit entry keeps the placeholders.
- The terms are set with `acme.redaction.terms`. The default is the list of health terms in English and French.

## Consequences

- A new agent in any application gets redaction by injecting one interface, or by adding the input guardrail.
- The prompt of `DamageAgent` names the new placeholders, so its prompt version changes. Audit entries recorded before keep `[redacted]`.
- A stored text that was redacted cannot be restored later. Restoring after a restart would need a store of health data, which needs its own decision.
- Restoring gives the text in composed Unicode form. It looks the same, but its bytes can differ.
- A model can drop or change a placeholder. An unknown placeholder stays in the text.
