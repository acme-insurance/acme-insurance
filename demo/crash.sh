#!/usr/bin/env bash
# Demo moment 2: Claims is killed just after the adjuster approves Marie's claim.
# After the restart nothing is lost and nothing is done twice.
#
# Usage: demo/crash.sh [--no-pause]
# Needs the Compose stack to be up (see demo/README.md), curl and jq.
# Environment: CLAIMS_URL, PRICING_URL, CRM_URL, ACME_DEMO_TIMEOUT_SECONDS (seconds per wait, default 120).
set -euo pipefail

CLAIMS_URL=${CLAIMS_URL:-http://localhost:8080}
PRICING_URL=${PRICING_URL:-http://localhost:8085}
CRM_URL=${CRM_URL:-http://localhost:8090}
TIMEOUT=${ACME_DEMO_TIMEOUT_SECONDS:-120}
PAUSE=true

for arg in "$@"; do
  case "$arg" in
    --no-pause) PAUSE=false ;;
    *) echo "Unknown argument: $arg. Usage: $0 [--no-pause]" >&2; exit 2 ;;
  esac
done

cd "$(dirname "$0")/.."

fail() {
  echo "FAILED: $*" >&2
  exit 1
}

say() {
  echo
  echo "== $*"
}

pause() {
  if [ "$PAUSE" = true ]; then
    read -r -p "-- Press Enter to continue " _ || true
  fi
}

# Prints the body of a GET, as the adjuster. Fails on a non-2xx answer.
get() {
  curl -fsS --max-time 10 -u dupont:demo "$1"
}

# wait_for <description> <command...>: runs the command every second until it succeeds or ACME_DEMO_TIMEOUT_SECONDS passes.
wait_for() {
  local what=$1
  shift
  local deadline=$((SECONDS + TIMEOUT))
  until "$@" >/dev/null 2>&1; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      fail "$what did not happen within ${TIMEOUT}s"
    fi
    sleep 1
  done
}

claim_status() {
  get "$CLAIMS_URL/claims/$CLAIM_ID" | jq -r .status
}

has_status() {
  [ "$(claim_status)" = "$1" ]
}

claims_ready() {
  curl -fsS --max-time 5 "$CLAIMS_URL/q/health/ready"
}

claims_down() {
  ! curl -sS --max-time 3 -o /dev/null "$CLAIMS_URL/q/health/ready"
}

count() {
  get "$1" | jq length
}

at_least_one() {
  [ "$(count "$1")" -ge 1 ]
}

command -v jq >/dev/null || fail "jq is not installed"

say "Marie registers her hail claim"
CLAIM_ID=$(curl -fsS --max-time 30 -u marie:demo -X POST "$CLAIMS_URL/claims" -H 'Content-Type: application/json' -d '{
  "policyNumber": "CAR-2024-0042",
  "incidentDate": "2026-11-20",
  "incidentType": "HAIL",
  "description": "Hail damaged the roof, the hood and the windscreen",
  "documentIds": ["DOC-EST-1001", "DOC-IMG-1001", "DOC-IMG-1002", "DOC-IMG-1003"]
}' | jq -er .id) || fail "the claim was not registered"
echo "Claim $CLAIM_ID"

say "Waiting for the adjuster step"
wait_for "the claim reaching AWAITING_ADJUSTER" has_status AWAITING_ADJUSTER
echo "Status: AWAITING_ADJUSTER"
pause

say "The adjuster approves 4,800.00 EUR"
curl -fsS --max-time 30 -u dupont:demo -X POST "$CLAIMS_URL/claims/$CLAIM_ID/decision" -H 'Content-Type: application/json' \
  -d '{"outcome": "APPROVED", "amount": "4800.00", "adjuster": "j.dupont", "rationale": "The repair estimate is fair."}' \
  >/dev/null || fail "the approval was not accepted"
echo "Approval answered."

say "Killing Claims"
docker compose kill acme-claims || fail "docker compose could not kill acme-claims"
wait_for "Claims going down" claims_down
echo "Claims is down."
pause

say "Starting Claims again"
docker compose start acme-claims || fail "docker compose could not start acme-claims"
wait_for "Claims coming back" claims_ready
echo "Claims is back."

say "Waiting for PAID"
wait_for "the claim reaching PAID" has_status PAID
echo "Status: PAID"

# The other applications may still be handling the events: wait until each has its record.
wait_for "Pricing recording the loss" at_least_one "$PRICING_URL/claims/$CLAIM_ID/losses"
wait_for "CRM recording the interaction" at_least_one "$CRM_URL/claims/$CLAIM_ID/interactions"

say "Result"
echo "Payments:     $(count "$CLAIMS_URL/claims/$CLAIM_ID/payments")"
echo "Losses:       $(count "$PRICING_URL/claims/$CLAIM_ID/losses")"
echo "Interactions: $(count "$CRM_URL/claims/$CLAIM_ID/interactions")"
