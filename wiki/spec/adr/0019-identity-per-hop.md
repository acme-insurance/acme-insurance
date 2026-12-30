# 19. People and workloads identified at every hop

Status: proposed

## Context

Nothing in Acme is authenticated today. Any caller can read every claim, decide one, correct an IBAN, read the audit log or export agent calls. The audit log names agents and applications, never the person a step was done for. The proposal names this first among the roadblocks: "Each call carries the user and the workload, narrowed per hop". Its answer is OIDC with Keycloak, token exchange, and a recorded delegation chain (for example: the fraud agent, acting for Marie's claim, for the Claims workload).

People reach the applications only through the console, which proxies `/api/{app}/...` to Claims, Pricing and CRM. The applications don't call each other over REST: they talk over Kafka events (ADR 0003, ADR 0009). Agents receive typed facts and never health data (ADR 0009, ADR 0013, ADR 0014). Their least privilege comes from what they are given, not from access checks.

## Decision

- Keycloak is the identity provider, with one `acme` realm kept in the repository. Dev Services for Keycloak imports it in dev mode and tests. Compose runs a Keycloak container that imports the same file.
- The realm has four roles: `customer`, `adjuster`, `operator` and `regulator`. Demo users include Marie (a customer, linked to her customer id) and one adjuster.
- The console signs people in with the OIDC authorization code flow (`quarkus-oidc`, web-app). The proxy never forwards the console's own token. It exchanges it (Keycloak standard token exchange, through `quarkus-oidc-client`) for a token whose audience is the one target application, then forwards that.
- Claims, Pricing and CRM accept bearer tokens only (`quarkus-oidc`, service). Each endpoint states its roles with `@RolesAllowed`, and a token whose audience is another application is refused.
  - A customer reads and files only their own claims, and corrects the IBAN of their own claims only.
  - Adjusters read the queue and decide claims.
  - Operators read usage, the agent-call export and the stuck assessments.
  - The regulator reads decided claims and audit trails, and changes nothing.
- Each application is also a Keycloak client. That is its workload identity, used for its own calls (no person behind them).
- An event carries who it was produced for, as Kafka headers: `acme-on-behalf-of` (the person's subject, or none) and `acme-workload` (the client id of the producer). The outbox writes them in the business transaction. They are typed facts, never names or free text (ADR 0009).
- A new middleware component, `identity`, gives the application one interface, `CurrentActor`. It reads the person and workload from the request, or from the headers of the event being consumed. The audit log records both with every entry, so each entry reads as agent, for person, for workload. Application logic and tests depend on the interface, not on Keycloak.
- Tests use `@TestSecurity` for roles. One test per application uses Dev Services for Keycloak to check that a real token, and one meant for another application, are handled as decided. The e2e tests and demo scripts get tokens for the demo users from the Compose Keycloak, through `demo/token.sh`.

## Consequences

- Every endpoint, demo script and e2e test changes in one go. Each call needs a token, and an unauthenticated call gets 401.
- Keycloak adds a container to Compose and a Dev Service to the tests. The tests start one Keycloak, shared like the other Dev Services, which adds startup time.
- The audit trail answers "who was this done for", which step 13 needs: a decision can be traced to the adjuster who took it, and a payment to the customer who corrected the IBAN.
- The headers are trusted because they were written inside the producer's transaction, not because they are signed. A rogue producer on the broker could forge them. Signed events, Kafka ACLs and policy on topics (the proposal's Kroxylicious) are left for later.
- Agents get no identity of their own beyond their name in the chain. Filtering and re-authorising tools per call comes with the first agent that uses tools.
- Not covered: SPIFFE workload identity, mTLS between services and tenants. Each is a decision of its own.
