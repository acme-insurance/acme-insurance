# Demo scripts

## Why was this claim routed

`demo/why.sh <claim id>` answers "why was this claim routed to a person, and who decided?" from the audit trail of Claims (`GET /claims/{id}/audit`). It needs `bash`, `curl` and `jq`.

It prints, in order:

* the routing status, with its reasons;
* each agent call, with its model, prompt version and rationale;
* the coverage rationale;
* the decision, with its author and rationale.

It prints only what the audit trail holds, and never the input of an agent call.

```
demo/why.sh 5b0c7c1e-6a5e-4f0e-9d3a-0c5f8f1d2a77
```

Claims is read at `http://localhost:8080`. Set `CLAIMS_URL` to use another address.

When the claim has no audit trail, the script says so and exits with 1.

`MarieClaimAcrossApplicationsTest` in `acme-e2e` runs the script on the Compose stack after Marie's claim is approved (`mvn verify -Pe2e`).
