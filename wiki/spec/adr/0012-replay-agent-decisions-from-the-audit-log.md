# 12. Replay agent calls from the audit log as evaluations

Status: proposed

## Context

Step 13 of Marie's flow: six months later, the regulator asks why 600 hail claims from one garage were paid. `GET /claims/decided` and `demo/regulator.sh` answer what was decided and why. The founding document also asks the next question: "What would have changed last month?" A team that changes a prompt, or the model, wants to know which past calls would now answer differently, before the change is rolled out.

Each `agent-call` entry of the audit log already holds the actor, the model, the prompt version (a hash of the message templates), the typed input, the output and the token usage. The input is typed facts only: no health data reaches a prompt (compliance rules), so it can be sent to a model again.

Quarkus LangChain4j has evaluation testing (`quarkus-langchain4j-testing-evaluation-junit5`). A `Scorer` runs a function on `Samples` (parameters and an expected output). It compares each output with an `EvaluationStrategy`, which can be our own code, a semantic similarity or a model as judge, and produces an `EvaluationReport` with a score. Samples come from YAML or from a custom `SampleLoader`. AGENTS.md already plans evaluation tests for agent quality, off CI.

## Decision

- A replay is an evaluation run. Its samples are recorded `agent-call` entries: the recorded input is the parameter, the recorded output is the expected output. Its function is the agent as the application runs it today: current prompt, current model.
- The audit log can be exported. A middleware endpoint in `acme-middleware`, `GET /audit/agent-calls?actor=&from=&to=` with a cap on the number of entries, returns the `agent-call` entries of one actor, read-only. A `SampleLoader` in the test code of each application turns an export into `Samples` of that agent's input and output types.
- Each agent that can be replayed has an evaluation test with its own `EvaluationStrategy`. The application decides which fields count as a change: for example, a different fraud level is a change, a different wording of the rationale is not. Semantic similarity or a judge model can be added for the text fields, case by case.
- Replays run like other evaluation tests: by hand or on a schedule, with the real model and the OpenAI key, never on CI (AGENTS.md). The report lists the samples whose output changed, named after their claim id.
- Nothing is replayed inside a running application: no business data, decision or event can change.

## Consequences

- No replay engine to write and maintain. We reuse the scorer, the reports and the strategies of Quarkus LangChain4j, and the evaluation tests of agent quality and the replays are the same tool.
- A prompt or model change can be checked on real past cases before rollout, which is what the demo shows for step 13.
- The audit log becomes an input to tests. Its `agent-call` details are a contract: changing the shape of an agent's recorded input needs a loader for the old shape, or those entries cannot be replayed.
- An export leaves the application. It holds typed facts only, but it still names claims and policies, so it is handled as business data: not committed to the repository, kept outside the build output.
- A replay costs tokens, and it is not deterministic: the same model can answer differently. The report shows a difference, not a proof.
- The regulator does not get a button: a replay is a team's tool, and its report is what is shown.
- The evaluation testing modules are new test dependencies; their version follows the Quarkus LangChain4j platform.
