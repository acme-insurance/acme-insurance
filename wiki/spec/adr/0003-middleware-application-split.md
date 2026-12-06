# 3. Split application logic from middleware

Status: accepted

## Context

The demo shows AI-infused application transformation. Part of what we build is specific to Acme's insurance business; part is generic (auditing, memory persistence, ...) and could become a reusable AI-infused middleware layer. If both are mixed, the generic part cannot be extracted later and neither can be tested alone.

## Decision

- A **middleware component** has behavior not tied to insurance business logic and is reusable in other use cases. Insurance rules (coverage, fraud scoring, pricing, offers) are application logic.
- Each middleware component is defined by an interface, lives in its own package, and the application depends only on the interface.
- In-process events: Quarkus Signals between application components; CDI events between middleware components and between application and middleware.
- AI-infused logic is encapsulated in agents behind interfaces. Only agent implementations call the LLM.

## Consequences

- Application logic is testable without middleware, middleware without application logic, and agents without the model.
- Middleware components can later be moved into a separate layer without changing the application.
- Each new component requires deciding which side it belongs to; when unsure, it is application logic.
