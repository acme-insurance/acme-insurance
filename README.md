# Acme Insurance Demo

Acme is a fictitious mid-size European insurer: car, home and life, sold directly and through brokers, a few million policies. Its business boils down to three activities:

1. Claims come in, and we pay or we don't.
2. Every new contract changes the economics. Pricing and underwriting must follow the risk the company actually carries.
3. We sell more contracts, to new customers and to existing ones.

## Applications

The system is composed of multiple applications that communicate with each other through APIs (RPC and events over Kafka):

- **Claims**: Registers claims, checks coverage, manages the adjuster's work, decides.
- **Policy**: Contracts, coverage terms, endorsements.
- **Pricing and Underwriting**: Risk models, tariffs, renewal prices.
- **Sales and CRM**: Customer 360, offers, broker portal.
- **Payments**: Payment processing. Pays garages and customers, recovers money.
- **Documents**: Object storage plus a document service.

```mermaid
flowchart LR
  Customer([Customer or broker]) --> Claims
  Claims -- reads coverage --> Policy[Policy admin]
  Claims -- ClaimSettled --> Log[(Event log)]
  Log --> Payments
  Log --> Pricing[Pricing and underwriting]
  Log --> CRM[Sales and CRM]
  Pricing -- new tariffs --> Policy
  CRM -- new contracts --> Policy
```

## Why this demo?

This demo illustrates AI-infused application transformation: using AI to improve the customer experience, reduce costs and increase revenue. The company is fictitious, but the concepts and techniques apply to any industry.

What Acme's management wants from AI is not "a chatbot". It's money and customers:

* Handle simple claims in minutes, not days. Most car claims are small and boring. They should be decided fast, with a person only when it matters.
* Spend adjusters' time where it counts: large claims, suspicious ones, and customers Acme can't afford to lose.
* Pay less fraud without insulting honest customers.
* Keep the customer. Marie, whose car claim is borderline, also has her home and life insurance with Acme. Denying 4,800 euros might cost them three contracts. Today, the claims system doesn't know that. This is where the business value of crossing applications shows.
* Price the risk Acme actually carries. A hailstorm season, a wave of water damage in one region: pricing should learn from claims in weeks, not at the next annual review.
* Sell the right next contract to the right customer, at the right moment (just after a claim was handled well is a good moment).
* Stay compliant: explain every decision, keep a person in the loop where the law requires it, keep health data where it must stay.

## One claim end to end

```mermaid
sequenceDiagram
participant M as Marie
participant C as Claims app (+ agents)
participant A as Adjuster
participant L as Event log
participant P as Payments
participant Pr as Pricing (+ agent)
participant S as CRM (+ agent)
M->>C: claim, photos, estimate
C->>C: subagents extract, assess, check coverage, score fraud
C->>A: proposal + fraud flag (agent waits at a checkpoint)
A->>C: approve 4,800 (two days later)
C->>L: ClaimApproved (same transaction as the decision)
L->>P: pay the garage (idempotent)
L->>Pr: reassess risk profile and area exposure
L->>S: retention and next-best offer
```

## Current POC

The POC focuses on the Claims, Pricing and CRM applications. Payments and Documents are in-process fake implementations for now, but the demo is designed to be extended to them. In the Compose stack, Claims reads the Policy facts from tables that Debezium fills from the Policy database (ADR 0013); in dev mode, Policy is an in-process fake too.

| Module         | Content                                  | Port |
|----------------|------------------------------------------|------|
| `acme-api`     | Types shared between applications        | -    |
| `acme-identity` | Demo users, the security setting and who a call is for, shared by the applications and the console | - |
| `acme-middleware` | Middleware shared between applications (audit log, prompt versions) | - |
| `acme-claims`  | Claims application                       | 8080 |
| `acme-pricing` | Pricing and underwriting application     | 8085 |
| `acme-crm`     | Sales and CRM application                | 8090 |
| `acme-console` | Demo console: Lit UI and API proxy       | 8070 |

The acceptance test is Marie's claim, end to end, as described above: `MarieClaimAcrossApplicationsTest` in `acme-e2e`.

## Technology

- Java 25, Quarkus 4, Maven
- Quarkus LangChain4j with OpenAI models
- Kafka for cross-application events (Quarkus Messaging)
- PostgreSQL for persistence, Redis for caching where needed
- UI: Web Components (Lit, served with the Quarkus Web Bundler), modern CSS and HTML

## Build

```shell
mvn clean verify
```

Builds all applications and runs the tests (JVM mode only, no native build for now).

## Run

The OpenAI key is read from the environment:

```shell
export OPENAI_API_KEY=...
```

- **Dev mode**: run `mvn quarkus:dev` in an application module. Dev Services start Kafka, PostgreSQL and Redis automatically (Docker or Podman required).
- **"Prod"**: run the applications and their infrastructure with Docker Compose. Build the JVM packages, then start the stack with `OPENAI_API_KEY` set in your shell:

  ```shell
  mvn package
  docker compose up -d --build --wait
  ```

  Claims, Pricing and CRM listen on ports 8080, 8085 and 8090. Each has its own PostgreSQL database and keeps its data across restarts.

  The stack also runs `grafana/otel-lgtm`, which receives the traces of the three applications (ADR 0016). Open Grafana on http://localhost:3000 (admin/admin) and look in Explore, with the Tempo data source. The dashboard "Acme agents" (http://localhost:3000/d/acme-agents) shows the calls, the duration, the tokens and the shed calls of every agent; its source is `grafana/acme-agents.json`, which Grafana reads when it starts. The applications work without this container.

  Claims, Pricing and CRM create their tables with Flyway migrations (ADR 0018): `db/migration` in each of `acme-claims`, `acme-pricing` and `acme-crm`, and `db/middleware` in `acme-middleware` for `audit_log`. Hibernate only checks them. Databases created before this change are not migrated: delete the Compose volumes once with `docker compose down -v`.

  The same PostgreSQL also holds `acme_policy`, the database of the legacy Policy admin (customers, policies, coverages). `policy-db/` has its schema and seed, run once on an empty volume. PostgreSQL runs with `wal_level=logical` for Debezium (ADR 0013).

## Models per agent

`acme.llm.model-name` is the model of every agent. To move one agent to another model, set `acme.llm.models.<agent>`, for example `acme.llm.models.FraudAgent=gpt-6-sol`. Every agent runs without reasoning (`quarkus.langchain4j.openai.chat-model.reasoning-effort=none` in `acme-middleware`), so the model must accept that setting. The audit log and `GET /usage/tokens` follow the requested model. A name that is not an agent of the application fails the startup.

## End-to-end tests

Run the end-to-end suite from the repository root:

```shell
mvn verify -Pe2e
```

The suite removes the Compose stack of the checkout and its volumes before it starts and after it ends, so local demo data is lost.

Prerequisites:

- `docker compose` (the Docker Compose plugin). podman-compose does not work: version 1.6.0 fails because it does not support the inline `configs` content of `compose.yaml`.
- `jq`.
- [JBang](https://www.jbang.dev), for `FakeModelScriptTest`.

## Evaluation tests

Evaluation tests call the real OpenAI model, so a normal `mvn verify` skips them, with or without `OPENAI_API_KEY`. Run them with the `evaluation` profile, which runs only the tests tagged `evaluation`. The maintainer runs them before a merge that changes a prompt:

```shell
export OPENAI_API_KEY=...
mvn verify -Pevaluation -pl acme-claims -am -Dtest='*SteeringEvaluationTest' -Dsurefire.failIfNoSpecifiedTests=false
```

This covers the steering flag of `DamageAgent` (`DamageSteeringEvaluationTest`) and of `FraudAgent` (`FraudSteeringEvaluationTest`).

`FraudReplayEvaluationTest` replays recorded `FraudAgent` calls against today's prompt. It fails without the export file of the recorded calls:

```shell
mvn verify -Pevaluation -pl acme-claims -am -Dtest=FraudReplayEvaluationTest -Dsurefire.failIfNoSpecifiedTests=false -Dacme.replay.export=<absolute path>
```
