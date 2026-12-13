# 6. LLM call timeouts with SmallRye Fault Tolerance

Status: accepted

## Context

Every LLM call has a timeout (architecture.md, Constraints). In Claims, `org.acme.claims.llm.LlmCalls` provides it by hand: each agent implementation submits its AI Service call to the virtual-thread executor and waits twice `acme.llm.timeout`, to leave room for one guardrail reprompt. The caller already runs on a virtual thread, so the second thread only exists to time the call. Pricing and CRM will run agents too (ADR 0008) and would need the same helper.

Three options were compared:

- The OpenAI client timeout alone (`quarkus.langchain4j.openai.timeout`). It bounds each HTTP request, not the call with its reprompt, and it does not apply to a stub `ChatModel`, so tests cannot show that a call times out.
- The SmallRye Fault Tolerance programmatic API (`TypedGuard`). It reads the budget from `LlmConfig`, but needs about as much code as `LlmCalls`.
- SmallRye Fault Tolerance `@Timeout` on the AI Service method. quarkus-langchain4j documents this use. It bounds the whole call, reprompts included, on the caller's thread, and works with a stub `ChatModel` because the timeout interrupts the calling thread.

## Decision

- Each AI Service method (`@RegisterAiService` interface, `<Purpose>Agent`) carries `@Timeout`. No hand-written timeout code: no executor hop, no `Future.get` with a timeout.
- The annotation is on the agent interface, not on its LLM-backed implementation, so the implementation still catches the timeout, records the failed call in the audit log and wraps it in its own exception.
- Two settings, both under `acme.llm` in `LlmConfig`:
  - `acme.llm.timeout`: one model request. `quarkus.langchain4j.openai.timeout` references it.
  - `acme.llm.call-timeout`: the whole call, in seconds, including guardrail reprompts. `quarkus.fault-tolerance.global.timeout.value` references it, with `quarkus.fault-tolerance.global.timeout.unit=seconds`. The application fails to start when it is lower than twice `acme.llm.timeout`: the first answer and one guardrail reprompt (`quarkus.langchain4j.guardrails.max-retries=2`).
- Timeout values in `quarkus.*` keys only reference `acme.*` keys, so the rule "configuration under `acme.*`" still holds.
- No `@Retry`, `@Fallback`, `@CircuitBreaker` or `@RateLimit` for now. They come with the resilience iteration, each with its own decision. Guardrail reprompts stay the only retries.

## Consequences

- `LlmCalls` and the executor injected into each agent implementation are removed (#234). Pricing and CRM get the same behaviour with the dependency, the annotation and two config lines.
- Each application depends on `quarkus-smallrye-fault-tolerance`.
- A timeout test uses a stub `ChatModel` that sleeps past `acme.llm.call-timeout`.
- The timeout relies on interruption. If the OpenAI client does not react to the interrupt, the call ends only at the request timeout. #235 checks this against an HTTP server that never answers.
- `global` applies to every `@Timeout` in the application. A later `@Timeout` that needs another value uses the per-class key, `quarkus.fault-tolerance."<class>".timeout.value`.
