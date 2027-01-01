# Agent instructions

Read [README.md](README.md) first: it describes Acme, its applications, the end-to-end claim flow, the modules and how to build and run them.

## Way of working

- Use TDD: write a failing test first, make it pass, then refactor.
- `mvn clean verify` must pass before a change is done.
- Issues and pull requests follow the label-driven pipeline in [.sdlc/README.md](.sdlc/README.md).

## Technology rules

- All applications are Quarkus 4 applications, using Quarkus LangChain4j and OpenAI models. The OpenAI key comes from the `OPENAI_API_KEY` environment variable; never commit it.
- Java 25: use Java 25 constructs when possible, use virtual threads where it makes sense.
- Build with Maven. No native build for now.
- One Maven module per application: `acme-claims`, `acme-pricing`, `acme-crm`. Types shared between applications (event payloads, API DTOs) go in `acme-api`. Middleware used by more than one application goes in acme-middleware (ADR 0008). Demo users, the security setting and `CurrentActor` go in acme-identity, which the console also uses (ADR 0019). Applications never depend on each other's code, only on acme-api, acme-middleware and acme-identity: they talk over Kafka events and REST. Events carry typed facts only, never free text written by a customer, a garage or an adjuster (ADR 0009).
- Kafka for cross-application events (Quarkus Messaging for now).
- PostgreSQL for persistence. Redis for caching, only where needed.
- In dev mode and tests, rely on Dev Services for Kafka, PostgreSQL and Redis. Docker Compose is for the "prod" setup.
- Policy, Payments and Documents are in-process fake implementations for now.
- UI: Web Components (Lit) with modern CSS and HTML, no JS frameworks. Lit is served with the Quarkus Web Bundler.
- UI style like https://www.hadronic.com/. A CSS file extracted from that site will be added during the iteration; use it once it exists.

## Code style

- Imperative code on virtual threads (`@RunOnVirtualThread`). No Mutiny/reactive pipelines in application code. Never block the event loop.
- To run work on a virtual thread yourself, inject the Quarkus virtual-thread executor (`@VirtualThreads ExecutorService`, see https://quarkus.io/guides/virtual-threads/#inject-the-virtual-thread-executor). Never use `Thread.ofVirtual()`, `Thread.startVirtualThread()` or `Executors.newVirtualThreadPerTaskExecutor()`.
- CDI: `@ApplicationScoped` rather than `@Singleton`, never `new` a CDI bean.
- Use constructor injection whenever possible: every dependency, including `@ConfigMapping` interfaces, `@Channel` emitters, `@VirtualThreads ExecutorService` and `Instance<T>`, is a constructor parameter held in a `private final` field. No `@Inject` on fields or setters, and no `@ConfigProperty` fields, in `src/main`. `@Inject` on the constructor is optional when the class has only one. Exceptions: test classes (`@QuarkusTest`), where JUnit creates the instance and `@Inject` fields are the norm; and a dependency cycle between two beans, which you break by redesigning, or else with `Instance<T>` taken through the constructor.
- Configuration through `@ConfigMapping` under an `acme.*` prefix. No hard-coded URLs, ports or credentials.
- Javadoc comments always use the multi-line form (`/**`, then ` * text`, then ` */`), even for one line.
- Records for value objects, events and DTOs. Return empty collections, never `null`. `Optional` only as a return type.
- REST endpoints take and return DTOs, never entities. Validate input at the boundary (`@Valid`, `@NotNull`, size limits).
- Quarkus REST produces and consumes JSON by default: no `@Produces` or `@Consumes` for JSON.
- Persistence with the Panache active record pattern (entities extend `PanacheEntity` and carry their queries), not repositories. Never build queries by string concatenation. `@Transactional` at clear boundaries.
- Kafka channels: choose the acknowledgment and failure strategy (dead letter or retry) explicitly.
- Send events to other applications with `OutboxEmitter<T>` (quarkus-messaging-outbox, ADR 0007), inside the business transaction, with `sendAndAwait`, from a virtual thread or a worker thread, never from the event loop. Never call `send` or `sendMessage`: they return a `Uni`, and an unsubscribed `Uni` stores nothing.
- Kafka consumers deduplicate on the `outbox-id` header: delivery is at least once, so a message can arrive twice.
- Never log PII, health data or secrets.
- When reviewing code, apply [.sdlc/code-review-rules.md](.sdlc/code-review-rules.md).

## Testing rules

- `@QuarkusTest` and JUnit 5, with AssertJ, RestAssured and Awaitility where appropriate. No Hamcrest.
- Avoid mocking frameworks: use real objects and test doubles instead.
- AI agents are tested without calling the real model: use a mock or a custom implementation of `ChatModel`.
- Evaluation tests (https://docs.quarkiverse.io/quarkus-langchain4j/dev/testing.html) are used to assess agent quality, but they do not run on CI for now.
- The target acceptance test is Marie's claim end to end (see README). It is not implemented yet.
- Keep the build fast. Each distinct `@TestProfile` restarts the application (about 5 s). Reuse an existing profile; add one only when no existing profile fits, and say why in the PR.
- Use a plain unit test when the code under test needs no database, Kafka or CDI wiring. Check a `@ConfigMapping` default or validation with `SmallRyeConfigBuilder`, not by starting the application.
- No fixed waits: no `Thread.sleep`, no `await().during(...)`, no polling for a fixed time. Wait for the condition. To check that a message changed nothing, first wait until the consumer has acknowledged every message, then check once.
- Release anything a test double holds (latches, blocked threads) at the end of the test class, or the application waits 60 s at shutdown.
- Test behaviour, not text. Do not write tests that read Javadoc, `pom.xml` or other source files, check a property value in `application.properties`, or check that a removed class is gone. An acceptance criterion about documentation, configuration wording or the build is checked in review.

## Architecture guidelines

- A **middleware component** has behavior that is not tied to Acme's insurance business logic: it is generic and reusable in other use cases. Examples: auditing, memory persistence. Insurance rules (coverage, fraud scoring, pricing, offers) are application logic.
- Isolate application logic from middleware components (they may later be extracted into an AI-infused middleware layer). The application logic must be testable without the middleware components.
- Each middleware component is defined by an interface, and the application depends on the interface, not the implementation. Middleware components live in separate packages.
- Use agents to encapsulate AI-infused logic. Agents must be testable without the AI model.
- Agents call the LLM through Quarkus LangChain4j AI Services (`@RegisterAiService` interfaces), never by calling `ChatModel` (or `ChatLanguageModel`) directly.
- Name every AI Service interface `<Purpose>Agent` (for example `FraudAgent`), never `<Purpose>AiService`. Keep the `Agent` suffix for AI Service interfaces only: the interface the application depends on and its LLM-backed implementation take another name (for example `FraudScorer` and `LlmFraudScorer`).
- Only agent implementations call the LLM, never application logic. Every LLM call has a timeout.
- For in-process event communication:
  - between application components, use [Quarkus Signals](https://quarkus.io/guides/signals/);
  - between middleware components, and between application and middleware, use CDI events.
- Middleware components must be testable without the application components.

## Compliance rules

- Health and medical data never goes into an LLM prompt. Agents only receive derived, non-medical flags.
- Every automated decision must be explainable: persist the rationale with the decision.
- Keep a person in the loop where the law requires it (for example, adjuster approval of flagged claims).
