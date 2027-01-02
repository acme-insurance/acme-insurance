#!/usr/bin/env bash
# Demo moment 4: a hailstorm brings many claims at once. Claims takes them all, assesses them at the pace the model
# allows, and loses none.
#
# Usage: demo/hailstorm.sh [--claims <number>] [--timeout <seconds>]
# Needs the Compose stack to be up (see demo/README.md), curl and jq.
# Each claim calls the model several times: use a fake model server unless you want to pay for 100 claims.
# Environment: CLAIMS_URL.
# Exit code: 0 when the storm ends and no claim is ASSESSMENT_FAILED, 1 otherwise, 2 for a wrong option.
set -euo pipefail

CLAIMS_URL=${CLAIMS_URL:-http://localhost:8080}
CLAIMS=100
TIMEOUT=600
INTERVAL=5

usage() {
  echo "Usage: $0 [--claims <number>] [--timeout <seconds>]" >&2
  exit 2
}

is_positive_integer() {
  [[ "$1" =~ ^[1-9][0-9]*$ ]]
}

while [ $# -gt 0 ]; do
  case "$1" in
    --claims) [ $# -ge 2 ] && is_positive_integer "$2" || usage; CLAIMS=$2; shift 2 ;;
    --timeout) [ $# -ge 2 ] && is_positive_integer "$2" || usage; TIMEOUT=$2; shift 2 ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

command -v jq >/dev/null || fail "jq is not installed"

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

file_claim() {
  curl -fsS --max-time 60 -u marie:demo -X POST "$CLAIMS_URL/claims" -H 'Content-Type: application/json' -d '{
    "policyNumber": "CAR-2024-0042",
    "incidentDate": "2026-11-20",
    "incidentType": "HAIL",
    "description": "Hail damaged the roof, the hood and the windscreen",
    "documentIds": ["DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"]
  }' | jq -er .id
}

# print_counts: reads the status of every claim of the storm and prints the number per status. Sets FAILED_CLAIMS and
# OPEN_CLAIMS.
print_counts() {
  local id
  : > "$WORK/statuses"
  while read -r id; do
    curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$id" | jq -r .status >> "$WORK/statuses" || echo UNKNOWN >> "$WORK/statuses"
  done < "$WORK/ids"
  echo "[$((SECONDS - START))s] $(jq -Rsr 'split("\n") | map(select(. != "")) | group_by(.) | map("\(.[0])=\(length)") | join(" ")' "$WORK/statuses")"
  FAILED_CLAIMS=$(grep -c '^ASSESSMENT_FAILED$' "$WORK/statuses" || true)
  OPEN_CLAIMS=$(grep -Ec '^(REGISTERED|ASSESSING|UNKNOWN)$' "$WORK/statuses" || true)
}

START=$SECONDS
echo "== The storm: $CLAIMS hail claims"
for i in $(seq "$CLAIMS"); do
  ( file_claim > "$WORK/id.$i" 2> /dev/null || : ) &
  # A burst of at most 20 requests at a time.
  if [ $((i % 20)) -eq 0 ]; then wait; fi
done
wait
cat "$WORK"/id.* 2> /dev/null > "$WORK/ids" || :
FILED=$(grep -c . "$WORK/ids" || true)
[ "$FILED" -eq "$CLAIMS" ] || fail "only $FILED of $CLAIMS claims were registered"
echo "Filed $FILED claims in $((SECONDS - START))s"

echo
echo "== Assessment"
while true; do
  print_counts
  if [ "$OPEN_CLAIMS" -eq 0 ]; then
    break
  fi
  if [ $((SECONDS - START)) -ge "$TIMEOUT" ]; then
    fail "the storm did not end within ${TIMEOUT}s: $OPEN_CLAIMS claims are still REGISTERED or ASSESSING"
  fi
  sleep "$INTERVAL"
done

echo
echo "The storm ended after $((SECONDS - START))s."
if [ "$FAILED_CLAIMS" -gt 0 ]; then
  fail "$FAILED_CLAIMS claims are ASSESSMENT_FAILED"
fi
