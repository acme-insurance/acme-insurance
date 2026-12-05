#!/usr/bin/env bash
# Creates or updates the sdlc: labels. Usage: .sdlc/create-labels.sh [owner/repo]
set -euo pipefail

repo_args=()
if [[ $# -gt 0 ]]; then repo_args=(--repo "$1"); fi

label() {
  gh label create "$1" --color "$2" --description "$3" --force ${repo_args[@]+"${repo_args[@]}"}
}

# State: exactly one per issue or PR, set by the orchestrator
label "sdlc:needs-triage"        1d76db "Entry gate: added by a maintainer; the pipeline may pick it up"
label "sdlc:proposal-pending"    1d76db "Triage posted a proposal; waiting for a maintainer"
label "sdlc:ready"               1d76db "Triage passed; waiting for implementation"
label "sdlc:in-progress"         1d76db "Implementation running"
label "sdlc:ci-failed"           d93f0b "CI red; the CI fix stage runs next"
label "sdlc:in-review"           1d76db "CI green; the reviewer agent runs next"
label "sdlc:changes-requested"   1d76db "Blocking review comments; the rework stage runs next"
label "sdlc:review-approved"     0e8a16 "Agent review passed; maintainer review next"
label "sdlc:needs-human"         d93f0b "Blocked: architecture conflict, cap reached or agent error"

# Reasons: set with a triage verdict
label "sdlc:triage/ambiguous"              fbca04 "Vague or contradictory wording"
label "sdlc:triage/too-big"                fbca04 "An epic: needs splitting"
label "sdlc:triage/no-dod"                 fbca04 "No testable definition of done"
label "sdlc:triage/conflicts-architecture" fbca04 "Contradicts the spec or architecture decisions"

# Control: valid only when a maintainer adds them (the orchestrator checks)
label "sdlc:proposal-approved"   5319e7 "Maintainer only: apply the pending proposal"
label "sdlc:arch-change"         5319e7 "Maintainer only: accepted architecture change; docs updated after merge"
label "sdlc:paused"              5319e7 "Maintainer only: the orchestrator skips this item"
label "sdlc:agent-proposed"      c5def5 "Created by an agent; a maintainer promotes it to sdlc:needs-triage"