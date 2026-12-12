---
name: sdlc-followups
description: Turn the leftover review comments and recorded follow-ups of one merged pipeline pull request into small GitHub issues. Use when asked to run /sdlc-followups <PR number>.
allowed-tools: Bash(gh pr view:*), Bash(gh pr diff:*), Bash(gh issue view:*), Bash(gh issue list:*), Bash(gh issue create:*), Bash(gh api:*), Bash(git:*), Read, Write, Grep, Glob
---

## sdlc-followups

* Input: a pull request number (argument). The PR is merged.
* You create issues. You never add labels (not even on the issues you create), never comment, and never change code: the orchestrator marks your issues `sdlc:agent-proposed` from your JSON, and a maintainer decides which ones enter the pipeline.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Sources

Collect candidate follow-ups from the PR only:

1. The non-blocking comments of every agent review: PR comments that start with `**Agent review:`.
2. The `Follow-ups` list in the PR body.
3. Maintainer review comments that were answered with "not changed" or "later" instead of a fix.
4. `TODO` or `FIXME` lines added by the PR: `gh pr diff <pr> | grep '^+.*\(TODO\|FIXME\)'`.

### Steps

1. **Gather.** `gh pr view <pr> --json title,body,comments,reviews,mergeCommit`, the inline comments (`gh api repos/{owner}/{repo}/pulls/<pr>/comments`) and the linked issue (`Closes #<n>`). Read `AGENTS.md`, `wiki/spec/architecture.md` and `.github/ISSUE_TEMPLATE/task.md`.
2. **Filter.** `git pull` on `main`, then drop a candidate when:
   - it is already fixed on `main` (check the code, not the comment);
   - an open issue already covers it (`gh issue list --state open --search "<key words>"`);
   - it is a matter of taste: naming, formatting, wording, unless it breaks a rule in `AGENTS.md`;
   - it contradicts `wiki/spec/` or an accepted ADR.
3. **Group.** Merge candidates that touch the same code and behaviour into one issue. File at most 5 issues for one PR; if more remain, keep the ones with the most impact on correctness, then on tests.
4. **Write.** Each issue follows the task template: Context (what was noticed, with a link to the PR comment or line), at most 5 acceptance criteria in Given/When/Then, Out of Scope, and `Depends on: None` or the issue it needs. It must pass the triage rubric in `.sdlc/README.md`: one reading, small, testable, consistent with the spec. Create it with `gh issue create --title "<verb-first title>" --body-file <file>` and no `--label`.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it, listing the issues you created (an empty list when none):

```json
{"stage": "followups", "pr": 45, "issues": [101, 102]}
```
