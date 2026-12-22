---
name: sdlc-review
description: Review one pipeline pull request against its issue, the spec and the code review rules. Use when asked to run /sdlc-review <PR number>.
allowed-tools: Bash(gh pr view:*), Bash(gh pr diff:*), Bash(gh pr checkout:*), Bash(gh issue view:*), Bash(git:*), Bash(mvn:*), Read, Grep, Glob
---

## sdlc-review

* Input: a pull request number (argument). CI is green on it.
* You are not the author. Judge the change only by the issue, the spec and the rules: do not trust the PR description's claims, check them.
* Read-only: you never push, comment, approve or change labels. The orchestrator posts your review as one PR comment and sets the labels from your JSON.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Steps

1. **Gather.** `gh pr view <pr> --json title,body,headRefName,commits,files`. Find the issue from `Closes #<n>` and read it: `gh issue view <n> --json title,body,labels`. Read `AGENTS.md`. Then run `cat .sdlc/code-review-rules.md wiki/spec/architecture.md` as a command of its own: no `head`, no `tail`, and no other output in the same command, because a long output is cut. The orchestrator refuses an approval when the transcript does not show every line of `code-review-rules.md`. List `wiki/spec/adr/` and read in full every ADR on a subject the PR touches.
2. **Check out.** `gh pr checkout <pr>`. Read `gh pr diff <pr>` and every changed file in full, plus the code it calls.
3. **Acceptance criteria.** For each criterion of the issue (AC1, AC2, ...), find the test that proves it, read it, and decide whether it really checks the stated Given/When/Then. `met` is true only when such a test exists and would fail without the code. Evidence is the test, as `Class#method`, or why it is missing. Every criterion of the issue appears once in `criteria`.
4. **Tests first.** The first commit of the PR must hold the tests, plus stub signatures at most. Check it out (`git checkout <first commit>`) and run only the new tests in their module (`mvn -B -pl <module> -am verify -Dtest=<classes> -Dsurefire.failIfNoSpecifiedTests=false`). `tests_first` is true only if that commit has no real implementation and the new tests fail there. Dependency changes (`pom.xml`, BOM), configuration properties and interfaces, records or `@ConfigMapping` types the tests need to compile count as stubs, not implementation. Go back to the PR head afterwards. Report a tests-first problem only through `tests_first`: never as a comment, blocking or not, because rework cannot rewrite commits that are already pushed.
5. **Spec and rules.** Look for contradictions with the architecture and the ADRs, and for violations of `AGENTS.md` and `code-review-rules.md` (when they differ, `AGENTS.md` wins). Look hardest at:
   - **AI and compliance:** code that calls an LLM outside an agent implementation; an LLM call with no timeout; an agent that calls `ChatModel` or `ChatLanguageModel` directly instead of going through a `@RegisterAiService` AI Service; an AI Service interface whose name does not end with `Agent`, or a type that is not an AI Service whose name ends with `Agent`; health or medical data reaching a prompt or a log; PII, tokens or secrets in logs, config files or the diff; an automated decision stored without its rationale.
   - **Architecture:** middleware that depends on application code; application code that depends on an agent or middleware implementation instead of its interface; one application depending on another's code instead of `acme-api`.
   - **Threading:** any Mutiny or reactive pipeline in application code; blocking calls on the event loop; endpoints or consumers that block without `@RunOnVirtualThread`; `synchronized` around a blocking call (pins the virtual thread); unprotected mutable shared state and check-then-act races; `CompletableFuture` on the common pool; virtual threads created with `Thread.ofVirtual()`, `Thread.startVirtualThread()` or `Executors.newVirtualThreadPerTaskExecutor()` instead of the injected `@VirtualThreads ExecutorService`.
   - **CDI and config:** field or setter injection in `src/main` (`@Inject` on a field or setter, a `@ConfigProperty` or `@Channel` field) where a constructor parameter would work; `new` on a CDI bean; `@Singleton` where `@ApplicationScoped` fits; values read outside a `@ConfigMapping` under `acme.*`; hard-coded URLs, ports or credentials.
   - **REST and persistence:** entities returned from endpoints; missing validation or size limits on any external input; wrong status codes; error responses that leak internals; queries built by concatenation; `@Transactional` missing or too wide; N+1 loads in loops; unbounded result sets.
   - **Messaging:** a Kafka channel without an explicit acknowledgment and failure strategy (dead letter or retry).
   - **Errors and resources:** empty catch blocks; `catch (Exception e)` or `catch (Throwable t)` without a reason; exceptions used for control flow; resources not closed with try-with-resources; exception messages without context; user input written to logs unsanitized; external calls without a timeout.
   - **Values:** mutable value objects or DTOs that should be records; fields not `final` that never change; `null` returned for a collection; `Optional` as a field or parameter; raw types or unchecked casts.
   - **Tests:** tests that call a real model, use a mocking framework (including `@InjectMock`) or Hamcrest; vague assertions (`assertNotNull` alone); tests that check implementation details or depend on each other; missing error and boundary cases (empty, too long, out of range).
   - **Test speed:** a new `@TestProfile` where an existing one fits, or a `@QuarkusTest` or `QuarkusExtensionTest` for code a unit test could cover; `Thread.sleep`, `await().during(...)` or a fixed polling window; a test double that leaves a thread blocked after the class; tests that read Javadoc, poms or source files, or check that a removed class is gone.
   - **Scope:** changes outside the issue, or to paths the maintainer owns (`.github/`, `.sdlc/`, `.claude/`, `wiki/spec/`, `AGENTS.md`, `CLAUDE.md`).

   Report every group once in `focus`, under the name above. `status` is `checked` when you looked for its problems in this change, and `evidence` says what you looked at (a file, a search, a finding). It is `n/a` when the change has nothing the group covers, and `evidence` says why. Never write `checked` for a group you did not look at.
6. **Comments.** One comment per finding, on the changed line it is about. Mark a finding `blocking` when it breaks a criterion, the spec, `AGENTS.md`, a security rule or a compliance rule, or when it is a real bug. Everything else (naming, small simplifications, ideas for later) is non-blocking. Say what is wrong and what would fix it, in one or two sentences. Do not comment on what is fine.
7. **Verdict.** `approve` when every criterion is met and there is no blocking comment; otherwise `changes`. `tests_first` does not change the verdict: the maintainer sees it in the review summary.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it:

```json
{
  "stage": "review",
  "pr": 45,
  "verdict": "approve | changes",
  "criteria": [{"id": "AC1", "met": true, "evidence": "ClaimResourceTest#registersAClaim"}],
  "focus": [{"group": "Threading", "status": "checked | n/a", "evidence": "ClaimResource runs on virtual threads; no shared state"}],
  "comments": [{"path": "acme-claims/src/main/java/...", "line": 42, "blocking": true, "body": "..."}],
  "tests_first": true
}
```
