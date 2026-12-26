# 16. Traces and metrics with OpenTelemetry

Status: accepted

## Context

The audit log says what each agent answered. It does not show how a claim moved through Claims, Kafka, Pricing and CRM, or where the time went. No application has traces or metrics. Quarkus LangChain4j 2.0.0 has listeners for model spans and for token, duration and cost metrics, and `quarkus-messaging-outbox` 0.2.0 has a tracing converter for its messages.

## Decision

- Claims, Pricing and CRM use the Quarkus OpenTelemetry extension for traces, and Micrometer for metrics.
- Spans use the OpenTelemetry `gen_ai.*` names that Quarkus LangChain4j emits. OpenInference names would need our own mapping.
- Spans and metrics never hold prompts, answers or tool arguments: they can carry customer text. The audit log stays the only record of the content of a call.
- The Compose stack gets one container that receives and shows traces and metrics (`grafana/otel-lgtm`). The applications work without it.
- Traces are for diagnosis and can be sampled or lost. The audit log is complete and fails the call when it cannot be written. An audit entry holds the trace id (ADR 0014).

## Consequences

- A claim can be followed from its registration to the offer in one screen, provided the trace context crosses the outbox. This has to be tested.
- One more container in the demo stack, with its memory.
- The trace id of an old audit entry can point to a trace that is gone.
