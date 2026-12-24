# 12. Replay agent calls from the audit log

Status: proposed

## Context

Step 13 of Marie's flow: six months later, the regulator asks why 600 hail claims from one garage were paid. `GET /claims/decided` and `demo/regulator.sh` answer what was decided and why. The founding document also asks the next question: "What would have changed last month?" A team that changes a prompt, or the model, wants to know which past calls would now answer differently, before the change is rolled out.

Each `agent-call` entry of the audit log already holds the actor, the model, the prompt version (a hash of the message templates), the typed input, the output and the token usage. The input is typed facts only: no health data reaches a prompt (compliance rules), so it can be sent to a model again.

## Decision

- A replay runs an agent again on the recorded inputs of its past `agent-call` entries, with the prompt and model the application runs today, and compares the new output with the recorded one.
- Replay is a middleware component in `acme-middleware`: it reads entries, calls back the application, and reports. The application registers, per agent, how to read a recorded input and how to call its agent on it. Comparing two outputs is also given by the application, because only it knows which fields matter (for example the fraud level, not the wording of the rationale).
- A replay never writes business data: no claim, decision, payment or event changes. It only records its own `agent-replay` audit entries, so a replay's own cost appears in the token usage report.
- A replay is started by a person, on one agent and a time window, with a cap on the number of calls. Each application exposes it at `POST /replays`, and the result is a report: calls replayed, calls whose output changed, and the ids of those claims.
- Replays use the same agents, timeouts and token budgets as live calls, and run at a low priority: under the assessment limit (#498), never in front of live claims.

## Consequences

- A prompt or model change can be judged on real past cases, which is what the demo shows for step 13.
- The audit log becomes an input to code. Its `agent-call` details are a contract: changing the shape of an agent's recorded input needs a way to read the old shape, or those entries cannot be replayed.
- Replays cost tokens. The cap and the token report keep that visible.
- A replay is not deterministic: the same model can answer differently. The report shows a difference, not a proof.
- Entries recorded before this ADR are replayable only if their input still maps to the agent's input type.
