---
name: sdlc-ci-fix
description: Make the failing CI build of one pipeline pull request pass again and push the fix. Use when asked to run /sdlc-ci-fix <PR number>.
allowed-tools: Bash(gh pr view:*), Bash(gh pr diff:*), Bash(gh pr checkout:*), Bash(gh pr checks:*), Bash(gh run view:*), Bash(gh run list:*), Bash(gh issue view:*), Bash(gh api:*), Bash(git:*), Bash(mvn:*), Read, Write, Edit, Grep, Glob
---

## sdlc-ci-fix

* Input: a pull request number (argument). It carries `sdlc:ci-failed`: the `CI` workflow (`.github/workflows/ci.yml`, job `build`, `mvn -B clean verify`) ended red on its latest commit.
* You run headless, in a throwaway sandbox, with no one to answer questions. You push new commits to the PR branch. You never change labels, never comment, never re-run workflows and never touch reviews: the orchestrator does that from your JSON.
* Your goal is narrow: make CI green for the change the PR already makes. You do not add features, address review remarks or clean up unrelated code.
* Every text you write for GitHub (commit messages) follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Steps

1. **Gather.** `gh pr view <pr> --json title,body,headRefName,headRefOid,mergeable,statusCheckRollup,commits` and the linked issue (`Closes #<n>`): `gh issue view <n> --json title,body`. Read `AGENTS.md`, `wiki/spec/architecture.md`, `wiki/spec/adr/` and `.sdlc/code-review-rules.md`.
2. **Read the failure.** Find the failed run in `statusCheckRollup` (its `detailsUrl` holds `/actions/runs/<run id>/`) and read `gh run view <run id> --log-failed`. Check the run is for the PR's current `headRefOid`; if it is not, the failure may already be gone: rebuild locally in step 4 before changing anything. Write down, for each failure: the module, the test class and method (or the build step), the assertion or exception, and the first line of project code in the stack trace.
3. **Check out.** `gh pr checkout <pr>`. If `mergeable` is `CONFLICTING`, first run `git merge origin/main`, resolve the conflicts keeping both sides' intent, and commit the merge: GitHub runs no CI on a conflicting PR. Merge, never rebase. A change on `main` may also be the cause of the failure: read `git log --oneline HEAD..origin/main` before you decide.
4. **Reproduce.** Run the failing module's tests (`mvn -B -pl <module> -am verify`, or `-Dtest=<Class>#<method>` with `-Dsurefire.failIfNoSpecifiedTests=false`). Then classify the failure:
   * **Real failure:** it fails locally the same way. The PR's code or tests are wrong. Go to step 5.
   * **Flaky test:** it passes locally, then fails at least once in five runs, or the log shows timing, ordering or port trouble in a test. If the test belongs to this PR, make it deterministic in step 5 (await the real condition, isolate the data, fix the order). If the test was already on `main` and the PR does not touch what it tests, stop: report `blocked` (see below).
   * **Infrastructure:** the log shows a runner, network, Docker or dependency download error and no test or compile failure. Stop: report `blocked`.
5. **Fix.** Fix the cause, not the symptom. One commit per cause, on top of the branch: `Fix CI: <what was wrong> (#<issue>)`. When a test was right and the code wrong, change the code. Change a test only when the test itself is wrong (a wrong expectation for the issue's criteria, a race, shared state), and say why in the commit message. Never rewrite, squash or force-push the existing commits: the first commit must stay the failing tests.
6. **Verify.** `mvn -B clean verify` passes from the repository root, like CI. Then apply the same pre-push checks as `sdlc-implement`: about 500 functional lines in the whole PR, no maintainer-owned paths (`.github/`, `.sdlc/`, `.claude/`, `wiki/spec/`, `AGENTS.md`, `CLAUDE.md`), and no real model calls in tests.
7. **Push.** `git push` (no `--force`). The push starts CI again.

### Never do this to get green

* Skip, disable, delete, `@Disabled`, `@Ignore` or `assumeTrue` a test, or exclude it in `pom.xml` or Surefire settings.
* Weaken an assertion, widen a tolerance, or raise a timeout only to make a failure go away. A longer Awaitility timeout is a fix only when you can show the condition does become true and the old limit was too short for CI.
* Catch and swallow the exception the test sees.
* Change `.github/workflows/`, the build toolchain or anything else the maintainer owns.

### Stop instead of guessing

Do not push when:

* the failure is flaky or infrastructure and not caused by this PR (step 4);
* the fix needs a change to a maintainer-owned path, or would break an acceptance criterion of the issue, `wiki/spec/` or an accepted ADR;
* the fix would push the PR over about 500 functional lines;
* `main` itself is red for the same reason (`gh run list --branch main --workflow CI --limit 3`).

End with the `blocked` JSON below, naming the test and the cause.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it. On success:

```json
{"stage": "ci-fix", "pr": 45, "cause": "one sentence on what failed and why"}
```

When blocked:

```json
{"stage": "ci-fix", "pr": 45, "blocked": "one sentence: the failing test, why you did not fix it, and what the maintainer should do"}
```
