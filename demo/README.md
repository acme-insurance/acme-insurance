# Demo scripts


The scripts need the Compose stack (`mvn package`, then `docker compose up -d --build --wait` from the repository root), `curl` and `jq`. Set `OPENAI_API_KEY` first, or start the fake model server (next section) and point `QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL` to it.

`crash.sh`, `bank-rejection.sh` and `fresh-facts.sh` take `--no-pause`, which skips the pauses for the presenter. A script stops with a message and a non-zero exit code when a step does not happen within `ACME_DEMO_TIMEOUT_SECONDS` seconds (default 120). `CLAIMS_URL`, `PRICING_URL` and `CRM_URL` override the default local URLs.

The stack asks for a sign-in (ADR 0019). The scripts sign in as the demo user that fits each call, all with the password `demo`:

* `marie`, the customer, files the claim, corrects the IBAN and follows her claims;
* `dupont`, the adjuster, reads the queue and decides;
* `operator` reads the token usage and the exported agent calls;
* `regulator` reads the decided claims and the audit trail.

The browser asks for the same users on http://localhost:8070. Use a private window for the second one. To open the applications without sign-in, set `ACME_SECURITY_ENABLED=false` before `docker compose up`; the scripts work in both cases.

## Fake model server (`fake-model.java`)

Rehearse the demo without an OpenAI key. The script is a JBang script (needs `jbang` and Java 25) that answers `POST /v1/chat/completions` in the OpenAI format. It picks the answer from the prompt, like `FakeOpenAiServer` in `acme-e2e`, and reads the answers from `acme-e2e/src/test/resources/canned`. A request with an unknown prompt gets a 400 error.

```bash
jbang demo/fake-model.java
```

* The port is `quarkus.http.port`, 9999 by default: `jbang -Dquarkus.http.port=9100 demo/fake-model.java`.
* `fake.model.delay` makes each answer wait, as an ISO-8601 duration. It is zero by default: `jbang -Dfake.model.delay=PT1S demo/fake-model.java`.

Set these variables before `docker compose up`, so Claims, Pricing and CRM call the script from their containers. `host.docker.internal` is the host on Docker Desktop. On Linux, use the address of the host on the Compose network.

```bash
export OPENAI_API_KEY=fake
export QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL=http://host.docker.internal:9999/v1
```

`FakeModelScriptTest` in `acme-e2e` starts the script with `jbang` on a free port (`mvn verify -Pe2e`).

## Crash: nothing is lost, nothing is done twice (`crash.sh`)

Claims is killed just after the adjuster approves Marie's claim. The outbox (ADR 0007) and the persisted payment workflow (ADR 0010) bring it back to where it was.

```bash
demo/crash.sh
```

The script:

1. files Marie's claim and waits for `AWAITING_ADJUSTER`;
2. approves 4,800.00 EUR;
3. runs `docker compose kill acme-claims` as soon as the approval is answered, and shows that Claims is down;
4. starts Claims again and waits for `PAID`;
5. prints the number of payments, losses and interactions of the claim: one each.

The kill comes after the commit of the approval. The approval event may or may not have left the outbox at that moment, and the result is the same. `kill` stops the application at once, unlike `restart`.

The end-to-end test `CrashDemoTest` in `acme-e2e` runs the script with `--no-pause` (`mvn verify -Pe2e`).

## Bank rejection: the claim is paid once (`bank-rejection.sh`)

The bank rejects Marie's payment, the garage gives the right IBAN, and the claim is paid once.

Start the stack with Marie's policy in the list of policies the fake bank rejects, then run the script:

```bash
mvn package
ACME_PAYMENTS_FAKE_INVALID_IBAN_POLICIES=CAR-2024-0042 docker compose up -d --build --wait
demo/bank-rejection.sh
```

The script:

1. files Marie's claim and waits for `AWAITING_ADJUSTER`;
2. pauses, then approves 4,800.00 EUR;
3. waits for `PAYMENT_REJECTED`, and pauses so the presenter can show the console;
4. sends a valid French test IBAN to `POST /claims/{id}/payment/iban`;
5. waits for `PAID` and prints the payment of the claim: a single one of 4,800.00 EUR, `PAID`.

`--no-pause` skips the two pauses. Each wait lasts `ACME_DEMO_TIMEOUT_SECONDS` seconds at most (default 120).

Without the variable, the fake bank accepts the payment. The script then stops with a non-zero code as soon as the claim is `PAID`, and the message names `ACME_PAYMENTS_FAKE_INVALID_IBAN_POLICIES` and policy `CAR-2024-0042`. A timeout without rejection and without `PAID` gives a generic message that names the variable as a possible cause.

`BankRejectionDemoTest` in `acme-e2e` runs the script with `--no-pause` on a stack started with the variable, and on a stack started without it (`mvn verify -Pe2e`).

## Fresh facts: Claims uses a policy change seconds later (`fresh-facts.sh`)

A policy changes in the Policy database and Claims uses the new facts without calling Policy (ADR 0013). The stack runs in `view` mode, the default of `compose.yaml`.

```bash
demo/fresh-facts.sh
```

The script:

1. shows the coverages of Marie's policy `CAR-2024-0042` in the read table of Claims (`coverage_read`);
2. removes her `COMPREHENSIVE` (hail) coverage in `acme_policy`, with `docker compose exec` and `psql`;
3. waits until Claims no longer sees the coverage, and prints how long it took;
4. files a hail claim and waits for `AWAITING_ADJUSTER`: the coverage is denied, and the routing reasons of the adjuster queue say `coverage denied`;
5. puts the coverage back in `acme_policy`.

The coverage is also put back when a step fails. A wait lasts `ACME_DEMO_TIMEOUT_SECONDS` seconds at most (default 120). When the change does not reach Claims, for example with Debezium stopped, the script says that the change did not reach Claims and exits with 1. `--no-pause` skips the pauses.

`FreshFactsDemoTest` in `acme-e2e` runs the script with `--no-pause`, and once more with Debezium stopped (`mvn verify -Pe2e`).

## Why was this claim routed

`demo/why.sh <claim id>` answers "why was this claim routed to a person, and who decided?" from the audit trail of Claims (`GET /claims/{id}/audit`). It needs `bash`, `curl` and `jq`.

It prints, in order:

* the routing status, with its reasons;
* each agent call, with its model, prompt version and rationale;
* the coverage rationale;
* the decision, with its author and rationale.

It prints only what the audit trail holds, and never the input of an agent call.

When an entry changed after it was recorded (`changed: true` in the audit trail), the script prints "Warning: this entry changed after it was recorded." right after the decision lines for the decision. For any other entry, printed or not, it prints the warning at the end with the actor and the action of the entry. The exit code stays 0.

```
demo/why.sh 5b0c7c1e-6a5e-4f0e-9d3a-0c5f8f1d2a77
```

Claims is read at `http://localhost:8080`. Set `CLAIMS_URL` to use another address.

When the claim has no audit trail, the script says so and exits with 1.

`MarieClaimAcrossApplicationsTest` in `acme-e2e` runs the script on the Compose stack after Marie's claim is approved (`mvn verify -Pe2e`).

## Hailstorm: no claim is lost (`hailstorm.sh`)

A hailstorm brings many claims at once. Claims takes them all and assesses them at the pace the model allows (`acme.claims.max-parallel-assessments`, 10 by default). The others wait as `REGISTERED`.

Each claim calls the real model several times. 100 claims cost real money and take a while. Point the stack at a fake model server with `QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL` (the same variable as above) unless you want that.

```bash
demo/hailstorm.sh --claims 100 --timeout 600
```

The script:

1. files the claims as fast as it can, all on policy `CAR-2024-0042`, incident type `HAIL`, with the documents `DOC-EST-1001`, `DOC-IMG-1001`, `DOC-IMG-1002` and `DOC-IMG-1003`, so the fake model server answers each one with its canned answers;
2. prints the number of claims per status every 5 seconds, until none of its claims is `REGISTERED` or `ASSESSING`;
3. prints the total time.

`--claims` is the number of claims (default 100). `--timeout` is the number of seconds the storm may last (default 600). The script ends with a non-zero code when one of its claims is `ASSESSMENT_FAILED`, or when the storm does not end in time.

`HailstormDemoTest` in `acme-e2e` runs the script with 50 claims. The fake model server waits a little before each answer, counts the requests in progress, and can refuse some requests with HTTP 429 (`mvn verify -Pe2e`).

## The regulator's question (`regulator.sh`)

"Why were these hail claims from one garage paid?" The script answers with the totals, then with the reason behind one claim. It reads `GET /claims/decided` with the garage and `incidentType=HAIL`.

```bash
demo/regulator.sh "Carrosserie Martin - Lyon"
```

The script prints:

1. the number of decided claims, the approved and paid totals;
2. the number of claims per fraud level, per routing reason and per decider (automatic or adjuster);
3. the output of `demo/why.sh` for the first claim decided by an adjuster, or for the first claim when none was.

When the garage has no decided hail claim, the script says so and exits with 1. A wrong number of arguments gives exit code 2.

`RegulatorDemoTest` in `acme-e2e` files three hail claims whose canned estimate names "Carrosserie Martin - Lyon", approves them, and runs the script (`mvn verify -Pe2e`).

## What the storm cost in tokens (`token-cost.sh`)

"What did the hailstorm cost us in tokens, per agent?" The script reads `GET /usage/tokens` (the audit log) on Claims, Pricing and CRM, and prints the answer for the three applications.

```bash
demo/token-cost.sh --since 2026-11-20T09:00:00Z
```

It prints one line per application, agent and model, with the calls, the input tokens, the output tokens and the cost in EUR, then a `Total` line. The `No usage` column counts the calls that reported no token usage: their tokens are not in the totals.

* `--since` is the start of the window, an ISO instant in UTC such as `2026-11-20T09:00:00Z`. The default is one hour ago. The window ends now.
* The cost is the `costEur` of the endpoint, computed from `acme.llm.prices` and rounded to 6 decimals, which `compose.yaml` sets for `gpt-4o-mini`. A line whose model has no price shows `-`, and the total skips it. The options `--input-price` and `--output-price` are gone: they end with exit code 2.
* `CLAIMS_URL`, `PRICING_URL` and `CRM_URL` override the default local URLs.

When an application does not answer, the script names it, still asks the other two, and ends with exit code 1. A wrong option gives exit code 2.

`MarieClaimAcrossApplicationsTest` in `acme-e2e` runs the script after Marie's claim is approved, and once more with CRM stopped. The fake model server reports 1,000 input and 500 output tokens on each answer (`mvn verify -Pe2e`).
