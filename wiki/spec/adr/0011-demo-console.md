# 11. A demo console in its own module

Status: accepted

## Context

The demo is shown to technical advisers. Today Marie's claim can only be followed through REST calls and logs. AGENTS.md and the architecture already name the UI stack: Web Components with Lit, served by the Quarkus Web Bundler, in the style of hadronic.com.

The story crosses three applications: Claims (8080), Pricing (8085) and CRM (8090). A browser page that called all three would need CORS on each and would know three base URLs. Applications never depend on each other's code.

The presenter also needs to reopen a claim after registering it. Claims serves one claim by id and the adjuster queue, but no list of claims.

## Decision

- A new module, `acme-console`, is a Quarkus application on port 8070. It holds no Acme business rules.
- It serves the UI: Lit components bundled by the Quarkus Web Bundler. Lit and the fonts come from mvnpm. No other JavaScript framework.
- It forwards `/api/claims/**`, `/api/pricing/**` and `/api/crm/**` to the three applications with Quarkus REST clients. Base URLs are configured under `acme.console.*`. The browser talks to one origin.
- The console depends on `acme-api` for the DTOs, and on no application module.
- Claims gains `GET /claims`, a paged list of claims, newest first, filterable by status.
- Claim status is polled while a claim is being assessed. Server-sent events can replace polling later.
- The style uses hadronic.com's design tokens as CSS custom properties, with the same names as the site's stylesheet. Components read only these properties.
- UI behaviour is tested in the browser with Quarkus Playwright, through its Dev Services: a Playwright server container, like the Kafka and PostgreSQL Dev Services.

## Consequences

- The three applications stay free of UI code and of CORS configuration.
- The console adds one container to `compose.yaml` and one module to the build.
- No browser is installed on the host. Tests need a container runtime, which CI (Docker) and the sandbox template (podman) already have. The first run pulls the Playwright image, which is large; pre-pulling it in the template saves that time on every sandbox.
- `GET /claims` is new public API. It exposes no more than `GET /claims/{id}` already does.
- `wiki/spec/architecture.md` lists `acme-console` in its modules table.
