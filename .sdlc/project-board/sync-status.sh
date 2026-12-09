#!/usr/bin/env bash
# Sets the Status of an issue or PR on the SDLC project board from its sdlc: state label.
# Usage: sync-status.sh <node-id> <state: open|closed> <comma-separated labels>
# Needs GH_TOKEN with read/write access to the organization's projects, and PROJECT_OWNER, PROJECT_NUMBER.
set -euo pipefail

node_id="$1"; state="$2"; labels=",$3,"

# The first state label wins, in the order of Pipeline.STATES. Keep in step with .sdlc/create-labels.sh.
status="Backlog"
if [[ "$state" == "closed" ]]; then
  status="Done"
else
  for pair in \
    "sdlc:needs-triage=Triage" \
    "sdlc:proposal-pending=Proposal pending" \
    "sdlc:ready=Ready" \
    "sdlc:in-progress=In progress" \
    "sdlc:ci-failed=CI failed" \
    "sdlc:in-review=Agent review" \
    "sdlc:changes-requested=Rework" \
    "sdlc:review-approved=Maintainer review" \
    "sdlc:needs-human=Needs human"; do
    if [[ "$labels" == *",${pair%%=*},"* ]]; then status="${pair#*=}"; break; fi
  done
fi

project=$(gh api graphql -f owner="$PROJECT_OWNER" -F number="$PROJECT_NUMBER" -f query='
  query($owner: String!, $number: Int!) {
    organization(login: $owner) {
      projectV2(number: $number) {
        id
        field(name: "Status") { ... on ProjectV2SingleSelectField { id options { id name } } }
      }
    }
  }')
project_id=$(jq -r '.data.organization.projectV2.id' <<<"$project")
field_id=$(jq -r '.data.organization.projectV2.field.id' <<<"$project")
option_id=$(jq -r --arg s "$status" '.data.organization.projectV2.field.options[] | select(.name == $s) | .id' <<<"$project")
if [[ -z "$option_id" ]]; then
  echo "::error::The project's Status field has no option named '$status'"
  exit 1
fi

# Adding an item that is already on the project returns the existing item.
item_id=$(gh api graphql -f project="$project_id" -f content="$node_id" -f query='
  mutation($project: ID!, $content: ID!) {
    addProjectV2ItemById(input: {projectId: $project, contentId: $content}) { item { id } }
  }' --jq '.data.addProjectV2ItemById.item.id')

gh api graphql -f project="$project_id" -f item="$item_id" -f field="$field_id" -f option="$option_id" -f query='
  mutation($project: ID!, $item: ID!, $field: ID!, $option: String!) {
    updateProjectV2ItemFieldValue(input: {projectId: $project, itemId: $item, fieldId: $field,
      value: {singleSelectOptionId: $option}}) { projectV2Item { id } }
  }' > /dev/null

echo "Status: $status"
