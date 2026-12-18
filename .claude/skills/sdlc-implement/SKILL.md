---
name: sdlc-implement
description: Implement one triaged GitHub issue for the SDLC pipeline and open its pull request. Use when asked to run /sdlc-implement <issue number>.
allowed-tools: Bash(gh issue view:*), Bash(gh pr create:*), Bash(gh pr view:*), Bash(git:*), Bash(mvn:*), Read, Write, Edit, Grep, Glob
---

## sdlc-implement

* Input: an issue number (argument). Triage passed it (`sdlc:ready`): it is small, has one reading, and fits the spec.
* You run headless, in a throwaway sandbox, with no one to answer questions. You push a branch and open a PR. You never comment on the issue and never add or remove labels: the orchestrator does that from your JSON.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Steps

1. **Read.** `gh issue view <n> --json title,body,labels`. Then read `AGENTS.md`, `README.md`, `wiki/spec/architecture.md`, `wiki/spec/adr/`, `.sdlc/code-review-rules.md` and `.github/PULL_REQUEST_TEMPLATE.md`. Explore the modules the issue touches and follow the patterns already there.
2. **Plan.** Map each acceptance criterion (AC1, AC2, ...) to one or more tests, and list the files you will change. Follow the speed rules in `AGENTS.md`, "Testing rules": reuse an existing `@TestProfile`, prefer a unit test when no database, Kafka or CDI wiring is needed, and never wait a fixed time. If the issue can still be read two ways, pick the reading that fits the spec and say which one in the PR summary.
3. **Branch.** `git switch -c sdlc/<n>-<slug>` from an up-to-date `main`, where `<slug>` is the issue title in lowercase words joined by `-`, at most 40 characters.
4. **Commit 1: failing tests.** Write the tests for every criterion, plus the smallest production signatures they need to compile (types, records, empty methods that throw `UnsupportedOperationException`). Dependencies (`pom.xml`, BOM), configuration properties and `@ConfigMapping` interfaces the tests need also belong in this commit: they are not the behaviour under test. Run only the new tests in their module (`mvn -B -pl <module> -am verify -Dtest=<classes> -Dsurefire.failIfNoSpecifiedTests=false`): they must compile and fail for the expected reason. The full build is for commit 2. Commit only that: `Test <behaviour> (#<n>)`.
5. **Commit 2: code.** Implement until `mvn -B clean verify` passes from the repository root. Refactor while green. Commit: `<Issue title> (#<n>)`. More commits after it are fine; never squash commit 1 into them.
6. **Check before pushing.**
   - Every criterion has a test that passes.
   - `git diff --stat main...HEAD`: about 500 changed lines of functional code at most (tests, docs and `.md` files do not count).
   - Nothing changed under `.github/`, `.sdlc/`, `.claude/`, `wiki/spec/`, or in `AGENTS.md` or `CLAUDE.md`. Those belong to the maintainer.
   - No test was skipped, disabled or weakened, and no test calls OpenAI or any other real model.
   - No secret, key or real personal data in the diff.
7. **Push and open the PR.** `git push -u origin sdlc/<n>-<slug>`. Then run `gh pr create --base main --title "<issue title>" --body-file <file>`, with the body following the PR template:
   - Summary in two or three lines, `Closes #<n>`, and the reading you chose if there was any doubt.
   - Each criterion as a ticked checkbox, with the test that proves it: `AC1: <criterion> (test: FooTest#barBaz)`.
   - Architecture impact: `None`, unless the issue carries `sdlc:arch-change`.
   - Anything you noticed but left alone goes in a `Follow-ups` list in the PR body, not in `TODO` comments in the code.

### Stop instead of guessing

Do not push and do not open a PR when:

* the issue contradicts `wiki/spec/` or an accepted ADR;
* the work needs a change to a path the maintainer owns (step 6);
* the diff would clearly exceed about 500 functional lines (the issue is too big);
* `mvn -B clean verify` cannot pass for a reason outside the issue (for example, a broken build on `main`, or containers that cannot start).

End with the `blocked` JSON below. The orchestrator escalates the issue to the maintainer with your reason.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it. On success:

```json
{"stage": "implement", "issue": 123, "pr": 45}
```

When blocked:

```json
{"stage": "implement", "issue": 123, "blocked": "one sentence on why, citing the spec file or criterion"}
```
