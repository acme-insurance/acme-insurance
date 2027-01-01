# 19. People and workloads identified at every hop

Status: accepted

## Context

Nothing in Acme is authenticated today. Any caller can read every claim, decide one, correct an IBAN, read the audit log or export agent calls. The audit log names agents and applications, never the person a step was done for. The proposal names this first among the roadblocks: "Each call carries the user and the workload, narrowed per hop". Its answer is OIDC with Keycloak, token exchange, and a recorded delegation chain (for example: the fraud agent, acting for Marie's claim, for the Claims workload).

People reach the applications only through the console, which proxies `/api/{app}/...` to Claims, Pricing and CRM. The applications don't call each other over REST: they talk over Kafka events (ADR 0003, ADR 0009). Agents receive typed facts and never health data (ADR 0009, ADR 0013, ADR 0014). Their least privilege comes from what they are given, not from access checks.

Keycloak is where this ends. It is also a container, a realm, token exchange, and a Dev Service in every test run. Roles, the checks on each endpoint and the delegation chain in the audit log don't depend on how a person signs in. They can come first.

## Decision

### Now: embedded users and roles

- Claims, Pricing, CRM and the console use the Quarkus embedded realm (`quarkus-elytron-security-properties-file`, `quarkus.security.users.embedded.*`) with HTTP Basic authentication.
- The users are defined once, in the defaults of `acme-identity`, with hashed passwords, never in plain text. They are demo users: Marie (a customer, linked to her customer id), one adjuster, one operator and one regulator. Compose can replace them through environment variables.
- There are four roles: `customer`, `adjuster`, `operator` and `regulator`. Each endpoint states its roles with `@RolesAllowed`, and an unauthenticated call gets 401.
  - A customer reads and files only their own claims, and corrects the IBAN of their own claims only.
  - Adjusters read the queue and decide claims.
  - Operators read usage, the agent-call export and the stuck assessments.
  - The regulator reads decided claims and audit trails, and changes nothing.
- The console asks the browser for the user's credentials, and its proxy forwards the same `Authorization` header to the target application. No hop is narrowed yet: each application sees the person's own credentials.
- An event carries who it was produced for, as Kafka headers: `acme-on-behalf-of` (the user name, or none) and `acme-workload` (the application name). The outbox writes them in the business transaction. They are typed facts, never names typed by a person or free text (ADR 0009).
- Identity has its own module, `acme-identity`: the users, the security setting and `CurrentActor`. The console needs them without the model, database and Kafka code of `acme-middleware`. `acme-identity` depends on no other Acme module. `acme-middleware` depends on it, because the audit log records the person.
- `acme-identity` gives the application one interface, `CurrentActor`. It reads the person from the security identity of the request, or from the headers of the event being consumed. The audit log records the person and the workload with every entry, so each entry reads as agent, for person, for workload. Application logic and tests depend on `CurrentActor`, not on the embedded realm.
- Security is off by default, behind one setting, `acme.security.enabled`. Off, every endpoint is open as today and `CurrentActor` reports no person; the workload header is still written. This lets the pieces land one by one without breaking the e2e tests and demo scripts.
- Tests use `@TestSecurity` for roles, with the setting on. The e2e tests and demo scripts move to the demo users' credentials, and Compose turns the setting on, in one change once every piece has landed.

### Later: Keycloak

- Keycloak replaces the embedded realm, with one `acme` realm kept in the repository, used by Dev Services and Compose.
- The console signs people in with the OIDC authorization code flow, and exchanges their token for one whose audience is the one target application (token exchange). Applications accept bearer tokens only and refuse a token meant for another application.
- Each application becomes a Keycloak client, which is its workload identity.
- Roles, `@RolesAllowed`, the event headers and `CurrentActor` stay as they are. The switch changes how a person is authenticated, not what they may do.
- It needs its own decision record, when the demo needs single sign-on or narrowed hops.

## Consequences

- Every endpoint, demo script and e2e test needs credentials once the setting is on. That switch is one change at the end, not spread over the issues.
- Until then, the default stack is as open as today. An endpoint whose `@RolesAllowed` is missing is only noticed with the setting on, so the tests check each endpoint with it on.
- No new container, no Dev Service, no change to test startup time.
- The audit trail answers "who was this done for", which step 13 needs: a decision can be traced to the adjuster who took it, and a payment to the customer who corrected the IBAN.
- Basic authentication sends the password with every call. It is acceptable for demo users behind the console, not for real customers. It also sends the person's own credentials to every application, which is the "too broad" token of the proposal. Keycloak fixes both.
- The event headers are trusted because they were written inside the producer's transaction, not because they are signed. A rogue producer on the broker could forge them. Signed events, Kafka ACLs and policy on topics (the proposal's Kroxylicious) are left for later.
- Agents get no identity of their own beyond their name in the chain. Filtering and re-authorising tools per call comes with the first agent that uses tools.
- Not covered: SPIFFE workload identity, mTLS between services and tenants. Each is a decision of its own.
