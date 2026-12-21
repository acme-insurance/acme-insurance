# Demo scripts

The scripts need the Compose stack (`mvn package`, then `docker compose up -d --build --wait` from the repository root), `curl` and `jq`. Set `OPENAI_API_KEY` first, or point `QUARKUS_LANGCHAIN4J_OPENAI_BASE_URL` to a fake model server.

Each script takes `--no-pause`, which skips the pauses for the presenter. A script stops with a message and a non-zero exit code when a step does not happen within `STEP_TIMEOUT` seconds (default 120). `CLAIMS_URL`, `PRICING_URL` and `CRM_URL` override the default local URLs.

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
