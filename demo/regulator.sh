#!/usr/bin/env bash
# Demo moment 13: the regulator asks "why were these hail claims from one garage paid?".
# Prints what was decided for the hail claims of a garage, then explains one of them with demo/why.sh.
#
# Usage: demo/regulator.sh <garage>
# Needs the Compose stack to be up (see demo/README.md), curl and jq.
# Environment: CLAIMS_URL (default http://localhost:8080).
# Exit code: 0 on success, 1 when the garage has no decided claim or Claims fails, 2 for a wrong option.
set -euo pipefail

if [ $# -ne 1 ] || [ -z "$1" ]; then
  echo "Usage: $0 <garage>" >&2
  exit 2
fi

garage=$1
base=${CLAIMS_URL:-http://localhost:8080}
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

command -v jq >/dev/null || fail "jq is not installed"

# summary <page>: the summary of the decided hail claims of the garage, one page of claim ids.
summary() {
  curl -fsS --max-time 30 -u regulator:demo --get "$base/claims/decided" --data-urlencode "garage=$garage" \
    --data-urlencode "incidentType=HAIL" --data-urlencode "page=$1" || fail "Claims did not answer for the garage '$garage'"
}

first=$(summary 0)
if [ "$(jq -r .decidedClaims <<< "$first")" = "0" ]; then
  echo "No decided claim found for the garage '$garage' and incident type HAIL" >&2
  exit 1
fi

jq -r --arg garage "$garage" '
  def money: (. * 100 | round) as $cents | "\($cents / 100 | floor).\("0\($cents % 100)" | .[-2:])";
  "Garage \($garage), hail claims",
  "",
  "Decided claims: \(.decidedClaims)",
  "Approved claims: \(.approvedClaims), rejected claims: \(.rejectedClaims)",
  "Approved amount: \(.approvedAmount | money) EUR",
  "Paid amount: \(.paidAmount | money) EUR",
  "",
  "Fraud level",
  (.claimsPerFraudLevel | to_entries | sort_by(.key)[] | "  \(.key): \(.value)"),
  "",
  "Routing reason (\(.claimsWithRoutingReasons) claims with at least one)",
  (if (.claimsPerRoutingReason | length) == 0 then "  none"
   else (.claimsPerRoutingReason | to_entries | sort_by(.key)[] | "  \(.key): \(.value)") end),
  "",
  "Decided by",
  "  automatic: \(.automaticDecisions)",
  "  adjuster: \(.adjusterDecisions)"
' <<< "$first"

# The first claim decided by an adjuster, or else the first claim.
chosen=$(jq -r '.claimIds[0] // empty' <<< "$first")
# adjusterDecisions counts the whole filter: when it is 0, no later page has an adjuster id.
page=0
summary_page=$first
while [ "$(jq -r .adjusterDecisions <<< "$first")" != "0" ]; do
  adjuster_id=$(jq -r '.adjusterClaimIds[0] // empty' <<< "$summary_page")
  if [ -n "$adjuster_id" ]; then
    chosen=$adjuster_id
    break
  fi
  page=$((page + 1))
  summary_page=$(summary "$page")
  [ -n "$(jq -r '.claimIds[]' <<< "$summary_page")" ] || break
done

echo
echo "== Why was claim $chosen decided this way?"
CLAIMS_URL=$base "$here/why.sh" "$chosen"
