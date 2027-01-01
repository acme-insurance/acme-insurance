# Architecture: acme-insurance

Status: accepted · Owner: wintermute-mind

## Purpose

A demo of AI-infused application transformation for Acme, a fictitious European insurer (car, home, life). The Claims, Pricing and CRM applications use AI agents to decide simple claims in minutes, focus adjusters on large, suspicious or high-value-customer claims, adapt pricing to claims within weeks, and propose the right next contract after a claim. It targets Acme's adjusters, underwriters and sales teams, and their customers and brokers. See the [README](../../README.md) for the business context and the end-to-end claim flow.

## Stack

- Java 25, Maven, Quarkus 4.0.1. JVM mode only, no native build for now.
- Imperative code on virtual threads. No reactive (Mutiny) code in the applications.
- LLM calls: Quarkus LangChain4j with OpenAI. The key comes only from `OPENAI_API_KEY`.
- Events between applications: Kafka, through Quarkus Messaging.
- Events to other applications: the transactional outbox of quarkus-messaging-outbox ([ADR 0007](adr/0007-transactional-outbox-with-quarkus-messaging-outbox.md)).
- Datastore: PostgreSQL. Redis for caching, only where needed. Dev Services in dev mode and tests, Docker Compose for "prod".
- UI: Web Components (Lit) served with the Quarkus Web Bundler.

## Modules

| Module         | Responsibility                                              | May depend on |
|----------------|-------------------------------------------------------------|---------------|
| `acme-api`     | Types shared between applications: event payloads, API DTOs | none          |
| `acme-identity` | Demo users, the security setting and `CurrentActor`, used by the applications and the console ([ADR 0019](adr/0019-identity-per-hop.md)) | none |
| `acme-middleware` | Middleware used by more than one application: audit log, prompt versions ([ADR 0008](adr/0008-shared-middleware-module.md)) | `acme-identity` |
| `acme-claims`  | Registers claims, checks coverage, adjuster work, decisions. Port 8080 | `acme-api`, `acme-middleware` |
| `acme-pricing` | Risk models, tariffs, renewal prices. Port 8085             | `acme-api`, `acme-middleware`    |
| `acme-crm`     | Customer 360, offers, retention, next-best offer. Port 8090 | `acme-api`, `acme-middleware`    |
| `acme-console` | Demo console: serves the Lit UI and forwards calls to the Claims, Pricing and CRM REST APIs ([ADR 0011](adr/0011-demo-console.md)). Port 8070 | `acme-api`, `acme-identity` |
| `acme-e2e`     | Test only: plays Marie's claim across Claims, Pricing and CRM on the Compose stack. Runs with `mvn verify -Pe2e`, not in the default build | `acme-api` |

Applications never depend on each other's code: they talk over Kafka events and REST. Claim events carry typed facts only, never free text ([ADR 0009](adr/0009-typed-facts-in-claim-events.md)). The payment saga is a Quarkus Flow workflow ([ADR 0010](adr/0010-payment-saga-with-quarkus-flow.md)). Policy, Payments and Documents are in-process fake implementations for now.

Inside each application:

- **Application logic**: Acme's insurance rules. Depends on agent and middleware interfaces only, never on their implementations.
- **Agents**: encapsulate AI-infused logic behind an interface.
- **Middleware**: generic, reusable behavior that is not tied to insurance (for example auditing, memory persistence). One interface per component, in its own package.
- In-process events: [Quarkus Signals](https://quarkus.io/guides/signals/) between application components; CDI events between middleware components and between application and middleware.

## Constraints (triage checks these)

- Application logic never calls the LLM directly; only agent implementations do.
- Application logic is testable without middleware; middleware is testable without application logic; agents are testable without the model (mock or custom `ChatModel`).
- No secrets in the repo or in config files.
- Every LLM call has a timeout and a test with a stubbed model.
- New public API needs an ADR.
- Health and medical data never goes into an LLM prompt; agents only receive derived, non-medical flags.
- PII, health data and secrets are never logged.
- Every automated decision persists its rationale, so it can be explained.
- A person stays in the loop where the law requires it (for example, adjuster approval of flagged claims).
- Data retention periods: not defined yet.

## Out of scope

- Real Policy, Payments and Documents applications (in-process fakes for now).
- Keycloak, tokens and token exchange (ADR 0019 starts with embedded users and roles).
- Native builds.
- Running evaluation tests on CI.

## Decisions

See [adr/](adr/). One file per decision.
