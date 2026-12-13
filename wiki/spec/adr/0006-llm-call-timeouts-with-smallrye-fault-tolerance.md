# 6. LLM call timeouts and retries with SmallRye Fault Tolerance

Status: accepted, amended on 2026-12-13 (retries, see the two Amendments)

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
- No `@Fallback`, `@CircuitBreaker` or `@RateLimit` for now. They come with the resilience iteration, each with its own decision. Retries follow the second Amendment below.

## Consequences

- `LlmCalls` and the executor injected into each agent implementation are removed (#234). Pricing and CRM get the same behaviour with the dependency, the annotation and two config lines.
- Each application depends on `quarkus-smallrye-fault-tolerance`.
- A timeout test uses a stub `ChatModel` that sleeps past `acme.llm.call-timeout`.
- The timeout relies on interruption. The calling thread stops waiting when it is interrupted, but the Quarkus REST client does not cancel the HTTP request: the abandoned connection stays open until `acme.llm.timeout` (see Amendment). #235 checks this against an HTTP server that never answers.
- `global` applies to every `@Timeout` in the application. A later `@Timeout` that needs another value uses the per-class key, `quarkus.fault-tolerance."<class>".timeout.value`.

## Amendment (2026-12-13): retries through Fault Tolerance

### Context

The first run of #235 pointed the OpenAI client at a server that never answers, with `acme.llm.call-timeout=1` and `quarkus.langchain4j.openai.timeout=10s`. `FraudScorer` threw after 11.6 seconds, not 1, and the server saw two requests 1.5 seconds apart. Two library behaviours add up:

- The OpenAI chat model retries on its own. `quarkus.langchain4j.openai.max-retries` defaults to 1 and is passed to LangChain4j `maxRetries(1)`, which means one retry, so two HTTP attempts.
- LangChain4j `RetryUtils.withRetry` stops retrying only when the thread is interrupted. When `@Timeout` interrupts the call, the Quarkus REST client (`InvocationBuilderImpl.unwrap`) turns the `InterruptedException` into a `ProcessingException` and clears the interrupt flag, without cancelling the request. So LangChain4j starts a second request after its back-off, and nothing interrupts that one: it waits for the full request timeout.

With the prod values (60 s call, 30 s request) a hung call can last about 90 seconds. Two retry mechanisms that do not see each other also make the bound of a call hard to state.

### Decision

- Retries of a model call go through SmallRye Fault Tolerance `@Retry`, on the same AI Service methods as `@Timeout`. The LangChain4j retry of the OpenAI chat model is turned off (`quarkus.langchain4j.openai.max-retries`, set to the value that gives a single attempt).
- `@Retry` retries only transient model errors: LangChain4j's retriable exceptions (server errors, rate limits, connection failures). It never retries a Fault Tolerance `TimeoutException` or a guardrail failure, which already had its reprompt.
- A new setting in `LlmConfig`: `acme.llm.max-retries`, default 1. `quarkus.fault-tolerance.global.retry.max-retries` references it.
- Each attempt has its own `acme.llm.call-timeout` (`@Timeout` sits inside `@Retry` in Fault Tolerance's order). The worst case of a call is `(acme.llm.max-retries + 1) × acme.llm.call-timeout` plus the retry delays.
- `acme.llm.timeout` is the hard bound on one HTTP request. After a `@Timeout` interrupt, the abandoned request still runs in the background until `acme.llm.timeout`, so it must stay short enough for that to be acceptable.
- Guardrail reprompts stay as they are (`quarkus.langchain4j.guardrails.max-retries=2`): they are a different kind of retry, on a wrong answer, inside one attempt.

### Consequences

- #248 implements this on the four agents. #235 then checks that a hung request ends at `acme.llm.call-timeout` with a single HTTP request.
- A timed-out attempt is not retried, so a hung model costs one `acme.llm.call-timeout`, not one per retry.
- Closing the abandoned connection at the interrupt needs a fix in the Quarkus REST client (cancel the request and restore the interrupt flag). It is upstream work, not in this repository.
- The OpenAI client builds its timeout with `Duration.toSeconds()`, so an `acme.llm.timeout` below one second becomes 0. Tests that use sub-second values with the real client must keep that in mind.

## Amendment 2 (2026-12-13): two attempts, until the extension allows one

Status: replaces the Decision of the first Amendment.

### Context

#248 tried to turn the LangChain4j retry off. quarkus-langchain4j 2.0.0 refuses `quarkus.langchain4j.openai.max-retries` below 1 (`OpenAiRecorder` fails startup), and 1 means two HTTP attempts. No configuration gives a single attempt.

Adding Fault Tolerance `@Retry` on top would multiply the attempts: up to four requests for `acme.llm.max-retries=1`.

### Decision

- The OpenAI chat model keeps its own retry at the minimum, `quarkus.langchain4j.openai.max-retries=1`: at most two HTTP attempts per model request. It is set explicitly in `application.properties`.
- No Fault Tolerance `@Retry`, and no `acme.llm.max-retries`.
- `@Timeout` and `acme.llm.call-timeout` stay as decided above.
- The bound of a hung call is about `acme.llm.call-timeout` + the LangChain4j back-off + `acme.llm.timeout`: the interrupt abandons the first request, and the second one runs to its own timeout. With the prod values (60 s and 30 s) that is about 90 seconds. To shorten it, lower `acme.llm.timeout`.
- This is revisited when quarkus-langchain4j accepts `max-retries=0`: then the first Amendment applies as written.

### Consequences

- #248 is not implemented. #235 checks the bound above: two requests, and the call ends about `quarkus.langchain4j.openai.timeout` after the timeout fires.
- Retries stay invisible to the audit log: one agent call can hide two HTTP requests.
- Upstream work: let `max-retries=0` through in quarkus-langchain4j, and cancel the request on interrupt in the Quarkus REST client.
