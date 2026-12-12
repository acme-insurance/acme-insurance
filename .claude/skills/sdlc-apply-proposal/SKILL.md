---
name: sdlc-apply-proposal
description: Apply an approved triage proposal to one GitHub issue for the SDLC pipeline. Use when asked to run /sdlc-apply-proposal <issue number>.
allowed-tools: Bash(gh issue view:*), Bash(gh issue edit:*), Bash(gh issue create:*), Bash(gh api:*), Read, Write, Grep, Glob
---

## sdlc-apply-proposal

* Input: an issue number (argument). A maintainer approved the triage proposal on it.
* You change the issue body, and for a split you create the sub-issues. You never comment, and never add or remove labels: the orchestrator does that. It sends the issue back to triage, or takes it out of the pipeline after a split.
* Every text you write for GitHub follows [`.sdlc/writing-style.md`](../../../.sdlc/writing-style.md). Read it before you write.

### Steps

1. `gh issue view <n> --json title,body,comments`. The proposal is the last comment whose body starts with `<!-- sdlc:proposal sha=`. Read `.sdlc/README.md` (sections "Triage rubric" and "Stage outputs") and `.github/ISSUE_TEMPLATE/task.md`.
2. Apply the proposal by its kind (it is named in the comment's first line, `(proposal: <kind>)`):
   - **rewrite:** replace the issue body with the proposed text.
   - **questions:** for each `#### Ambiguity`, the answer is the one ticked box (`- [x]` or `- [X]`), or the text after `Other:` when that line is ticked. Edit the issue body so it states each answer where it belongs (context, an acceptance criterion, out of scope). Keep everything else word for word. An ambiguity with no ticked box, or with more than one, is unanswered: leave that part of the body unchanged, so triage asks again.
   - **split:** create one issue per entry with `gh issue create`, using the task template sections, then link each as a sub-issue of `<n>` (`gh api repos/{owner}/{repo}/issues/<n>/sub_issues -F sub_issue_id=<id>`, where `<id>` is the new issue's numeric `id`, not its number). When a sub-issue needs another one first, name that one by its number under `### Depends on`: the orchestrator waits for it. Replace the body of `<n>` with one line per sub-issue. Do not add labels: a maintainer admits each sub-issue.
3. Write the new body to a file and apply it with `gh issue edit <n> --body-file <file>`. Never pass `--add-label` or `--remove-label`.
4. Do not invent decisions the maintainer did not make, and do not improve unrelated parts of the issue.

### Output

The JSON object goes at the end of your last message. Do not write it in an earlier message and then add a summary after it.

End with exactly one JSON object and nothing after it:

```json
{"stage": "apply-proposal", "issue": 123}
```

For a split, add the numbers of the sub-issues you created:

```json
{"stage": "apply-proposal", "issue": 123, "issues": [124, 125]}
```
