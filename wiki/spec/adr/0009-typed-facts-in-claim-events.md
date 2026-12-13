# 9. Typed facts in claim events, and the APIs of steps 10 to 12

Status: accepted

## Context

Pricing must update the hail exposure of an area after a claim, and CRM must know what the claim was about. `ClaimApproved` holds neither the kind of incident nor a place, and the claim has no location.

Events reach agents in other applications. Text written by a customer or a garage, such as the claim description or the estimate, can carry instructions to a model (the "lethal trifecta" of the founding document). Steps 10 to 12 also add REST endpoints, and new public API needs an ADR.

## Decision

- `ClaimApproved` gains `incidentType`, copied from the claim, and `region`, copied from the policy.
- `region` is an ISO 3166-2 code (`FR-69` for Lyon). It is where the vehicle or home is insured, a field of the policy record, so no customer input reaches it. Every policy record has one.
- Claim events carry typed facts only: ids, enums, amounts, currencies, codes and times. Never free text from a customer, a garage or an adjuster (description, estimate text, garage name, rationale).
- The new REST endpoints:

| Application | Endpoint | Purpose |
|-------------|----------|---------|
| Pricing | `GET /exposures/{region}?incidentType=` | Number and total of losses in a region over a period |
| Pricing | `GET /policies/{policyNumber}/risk` | Latest risk reassessment of a policy, with its rationale |
| CRM | `GET /offers?status=` | Offers to decide, oldest first, paged |
| CRM | `POST /offers/{id}/decision` | A sales rep approves or rejects an offer |
| CRM | `GET /retention-tasks` | Open retention tasks |
| Claims | `POST /claims/{id}/payment/iban` | A corrected IBAN after the bank rejected a payment |
| Claims | `GET /claims/{id}/audit` | The audit trail of a claim, in recording order, for an adjuster, the customer or the regulator |

- Request and response types of these endpoints go in `acme-api`.

## Consequences

- Pricing computes exposure per region without reading Claims or Policy data.
- The region is where the risk is insured, not where the hail fell. Placing the incident itself needs another decision.
- Adding a field to an event is backward compatible for consumers. Removing or renaming one needs an ADR.
- No agent downstream reads text the customer wrote, so these events do not carry the trifecta to other applications.
