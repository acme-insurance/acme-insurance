# 15. Resumable assessments

Status: accepted

## Context

An assessment calls four agents, one after the other. When Claims stops in the middle, the claim stays `ASSESSING` until `acme.claims.assessment-timeout` (10 minutes), then becomes `ASSESSMENT_FAILED`. After a transient model error the claim is assessed again from the start, so the calls that had succeeded are made and paid for again, and count again in the token budget of the claim.

Two options were compared:

- Run the assessment as a Quarkus Flow workflow, like the payment (ADR 0010). It resumes by itself, but the routing, the retry, the token budget and the limit on parallel assessments all have to move into it.
- Store the answer of each agent step, and skip the steps that have one.

## Decision

- Claims stores the typed answer of each agent step (estimate, damage, fraud, customer) when the step completes, in its own transaction, by claim id and step name, with a hash of the input of the agent.
- An assessment that starts again runs the steps made of code again, such as the coverage check, and builds the input of each agent. It uses a stored answer only when that input is the same. Otherwise it calls the agent again.
- A claim left in `ASSESSING` past the timeout goes back to `REGISTERED` while it has attempts left (`acme.claims.max-assessment-attempts`), and becomes `ASSESSMENT_FAILED` after that.
- The stored answers of a claim are deleted when its assessment ends, whatever the result. The audit log keeps the record of the calls.
- A crash between the answer of a model and its storage repeats that one call. Agent calls change nothing outside Claims, so this is safe.

## Consequences

- A restart costs at most one repeated agent call, plus the calls whose input changed.
- Policy facts can change between two attempts (ADR 0013). The fraud and customer agents are then called again when their input changed, so an old answer is never combined with new facts.
- The recovery of an interrupted claim still waits for the timeout. A shorter timeout must stay above the longest assessment.
- A prompt changed between two attempts applies only to the agents that are called again. Each audit entry names its prompt version.
- The stored answers hold the same data as the audit log, for a shorter time.
- If a later assessment has steps that wait for a person or run in parallel, moving it to Quarkus Flow is worth a new look.
