# 14. Agent calls through shared middleware

Status: accepted

## Context

Six classes wrap an agent: four in Claims, one in Pricing, one in CRM. Each one times the call, collects its tokens, builds the audit entry, records it and maps errors to its own exception. The copies have drifted:

- A failed call is recorded as plain text in Claims, and as `{"failed": ...}` in Pricing and CRM.
- Claims records the proposal step built from the answer. Pricing and CRM record the answer itself.
- The estimate, risk and offer agents never ask the model again after an incomplete answer.
- Only Claims limits its parallel work and retries after a rate limit. A burst of 100 approved claims made 100 model calls at once in Pricing. CRM acknowledges the message when the offer agent fails, so the offer is lost.

ADR 0006 puts the audit and the error handling in the `Llm...` class around each agent. ADR 0012 makes the `agent-call` details a contract, because replays read them.

Three ways to share the code were compared:

- A helper that each `Llm...` class calls. It keeps the classes, and most of their code.
- LangChain4j events. An observer sees every call, but not the claim id, and the health terms of the arguments are not redacted yet.
- An interceptor on the AI Service method, like `@Timeout`. A prototype on Pricing removed three classes and kept the existing tests, with one changed expectation.

## Decision

- `acme-middleware` provides an interceptor binding, `@AuditedAgentCall`, for AI Service methods. It records every call, failed or not, and raises one exception type, `AgentCallException`.
- One parameter carries the audit subject and is marked `@AuditSubject`. It is not part of the recorded input. A parameter marked `@NotAudited`, such as the content of a photo, is left out too.
- The interceptor runs outside Fault Tolerance, so a timeout is recorded. A call whose audit entry cannot be written fails, as today.
- What an agent receives must already be safe to record. Health terms are redacted before the call. The input guardrail stays as a second check.
- One format for the details of an `agent-call` entry, in every application:

| Field | Content |
|-------|---------|
| `model` | The model name that was requested |
| `servedModel` | The model name in the response, `null` when there is none |
| `promptVersion` | The hash of the message templates |
| `input` | The typed input. Several parameters are recorded by name |
| `output` | The answer of the agent, or `{"failed": "<fixed reason>"}` |
| `durationMs` | The duration of the call, reprompt included |
| `tokenUsage` | The input and output tokens of every request of the call |
| `traceId` | The trace of the call, `null` without tracing (ADR 0016) |

- Prices and reports use `model`, not `servedModel`.
- An agent needs an interface and an `Llm...` class only when code does more than call the model, such as `EstimateExtractor`. Otherwise the application injects the agent.
- Answers are checked with Bean Validation constraints on the answer record, by a shared output guardrail that asks the model again once and names the invalid fields.
- `acme.agents.max-parallel-calls` limits the agent calls that run at the same time in one instance, 10 by default. A call waits for a slot before its timeout starts.
- The rule that tells a transient model error from a final one moves from Claims to `acme-middleware`. Each application decides how to try again.
- The LLM settings of ADR 0006 have their defaults in the `acme-middleware` jar. An application sets its model name and overrides what it needs.

This amends ADR 0006 (where the call is recorded and wrapped) and ADR 0012 (the recorded output is the answer of the agent).

## Consequences

- A new agent needs its interface, its answer record and one annotation to be audited.
- The annotation works on injected beans only. Eight Claims test classes that create an `Llm...` class by hand must change.
- `demo/why.sh` no longer shows a rationale for the estimate, because code writes that sentence, not the agent.
- Entries recorded before this change keep the old format. The fields of a successful fraud entry that a replay reads do not change, so a fraud replay reads both. For another agent, a replay reads new entries only.
- With a limit on calls, Kafka messages wait longer. Each consumer must be checked against its limit on the age of unprocessed messages.
- `acme-middleware` depends on Bean Validation.
- AGENTS.md must follow: its rule on the `Llm...` class applies only to agents that need one.
