#!/usr/bin/env bash
# Explains why a claim was routed the way it was and who decided, from its audit trail.
# Usage: demo/why.sh <claim id>
# CLAIMS_URL sets the base URL of Claims (default http://localhost:8080).
set -euo pipefail

if [ $# -ne 1 ]; then
    echo "Usage: $0 <claim id>" >&2
    exit 2
fi

id=$1
base=${CLAIMS_URL:-http://localhost:8080}

body=$(mktemp)
trap 'rm -f "$body"' EXIT
status=$(curl -sS -u regulator:demo -o "$body" -w '%{http_code}' "$base/claims/$id/audit")
if [ "$status" = "404" ]; then
    echo "No audit trail found for claim $id" >&2
    exit 1
fi
if [ "$status" != "200" ]; then
    echo "Claims answered HTTP $status for the audit trail of claim $id" >&2
    exit 1
fi
if [ "$(jq 'length' "$body")" = "0" ]; then
    echo "No audit trail found for claim $id (the claim is not assessed yet)" >&2
    exit 1
fi

# The details of an entry are JSON text. The input of an agent call is never printed.
jq -r --arg id "$id" '
  def details: (.details | fromjson? // {});
  def delegation: if .workload then " " + (if .onBehalfOf then "for \(.onBehalfOf), " else "" end) + "by \(.workload)" else "" end;
  def entries($action): [.[] | select(.action == $action)];
  def warning: "Warning: this entry changed after it was recorded.";

  "Claim \($id)",
  "",
  "Routing",
  (entries("routing")[] | details
     | "  status: \(.status)",
       ((.reasons // [])[] | "  - \(.)")),
  "",
  "Agent calls",
  (entries("agent-call")[]
     | . as $entry | details
     | "  \($entry.actor): model \(.model // "unknown"), prompt version \(.promptVersion // "unknown")\($entry | delegation)",
       (.output.rationale // empty | "    rationale: \(.)")),
  "",
  "Coverage",
  (entries("coverage")[] | details
     | "  covered: \(.covered), payable amount: \(.payableAmount), deductible: \(.deductible)",
       "  rationale: \(.rationale)"),
  "",
  "Decision",
  (entries("decision")[] | . as $entry | details
     | "  \($entry.actor): \(.outcome), amount \(.amount // "none")\($entry | delegation)",
       "  rationale: \(.rationale)",
       (if $entry.changed == true then warning else empty end)),
  ([.[] | select(.changed == true and .action != "decision")] | if length > 0 then
    "",
    (.[] | warning, "  actor: \(.actor), action: \(.action)")
  else empty end)
' "$body"
