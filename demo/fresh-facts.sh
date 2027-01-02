#!/usr/bin/env bash
# Demo moment (ADR 0013): a policy changes in the Policy database and Claims uses the new facts seconds later,
# without calling Policy. Marie's hail coverage is removed in acme_policy, Claims sees the change, and a hail claim
# filed after it is denied and goes to an adjuster. The coverage is put back at the end, also when a step fails.
#
# Usage: demo/fresh-facts.sh [--no-pause]
# Needs the Compose stack in view mode (see demo/README.md), curl, jq and docker compose.
# Environment: CLAIMS_URL, ACME_DEMO_TIMEOUT_SECONDS (seconds per wait, default 120).
set -euo pipefail

CLAIMS_URL=${CLAIMS_URL:-http://localhost:8080}
TIMEOUT=${ACME_DEMO_TIMEOUT_SECONDS:-120}
POLICY=CAR-2024-0042
COVERAGE=COMPREHENSIVE
SINCE=2026-10-30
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

# sql <database> <statement>: runs a statement with psql in the postgres service and prints the rows.
sql() {
  docker compose exec -T postgres psql -U acme -d "$1" -v ON_ERROR_STOP=1 -tA -c "$2"
}

# The coverages of the policy in the read table of Claims, one name per line.
claims_coverages() {
  sql acme_claims "SELECT name FROM coverage_read WHERE policy_number = '$POLICY' ORDER BY name"
}

claims_has_coverage() {
  local names
  names=$(claims_coverages)
  grep -qx "$COVERAGE" <<<"$names"
}

# Succeeds only when psql works and the read table has no row for the coverage. A psql failure is not a "no".
claims_lacks_coverage() {
  local names
  names=$(claims_coverages) || return 1
  ! grep -qx "$COVERAGE" <<<"$names"
}

# Puts the coverage back in the Policy database. Runs on exit, so a failed step does not leave the demo changed.
restore() {
  if [ "$REMOVED" = true ]; then
    sql acme_policy "INSERT INTO coverages (policy_number, name, since) VALUES ('$POLICY', '$COVERAGE', '$SINCE') ON CONFLICT DO NOTHING" \
      >/dev/null 2>&1 || echo "WARNING: could not put $COVERAGE back on $POLICY in acme_policy" >&2
    REMOVED=false
  fi
}

# wait_for <description> <command...>: runs the command every second until it succeeds or the timeout passes.
wait_for() {
  local what=$1
  shift
  local deadline=$((SECONDS + TIMEOUT))
  until "$@" >/dev/null 2>&1; do
    if [ "$SECONDS" -ge "$deadline" ]; then
      fail "$what within ${TIMEOUT}s"
    fi
    sleep 1
  done
}

claim_status() {
  curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$CLAIM_ID" | jq -r .status
}

claim_awaits_adjuster() {
  [ "$(claim_status)" = AWAITING_ADJUSTER ]
}

# Prints the routing reasons of the claim in the adjuster queue, one per line. Fails when the claim is not in it.
routing_reasons() {
  local page=0 body
  while true; do
    body=$(curl -fsS --max-time 10 -u dupont:demo "$CLAIMS_URL/adjuster/claims?page=$page")
    if [ "$(jq length <<<"$body")" -eq 0 ]; then
      return 1
    fi
    if jq -e --arg id "$CLAIM_ID" 'any(.[]; .id == $id)' <<<"$body" >/dev/null; then
      jq -r --arg id "$CLAIM_ID" '.[] | select(.id == $id) | .routingReasons[]' <<<"$body"
      return 0
    fi
    page=$((page + 1))
  done
}

command -v jq >/dev/null || fail "jq is not installed"
REMOVED=false
trap restore EXIT

say "Claims sees these coverages of $POLICY"
claims_has_coverage || fail "Claims does not see $COVERAGE on $POLICY. Start the stack in view mode (see demo/README.md)."
claims_coverages
pause

say "Removing $COVERAGE from $POLICY in the Policy database"
REMOVED=true
sql acme_policy "DELETE FROM coverages WHERE policy_number = '$POLICY' AND name = '$COVERAGE'" >/dev/null \
  || fail "the coverage was not removed in acme_policy"
STARTED=$(date +%s%N)

say "Waiting for Claims to see the change"
wait_for "the change did not reach Claims" claims_lacks_coverage
echo "Claims saw the change after $(( ($(date +%s%N) - STARTED) / 1000000 )) ms."
claims_coverages
pause

say "Marie registers her hail claim"
CLAIM_ID=$(curl -fsS --max-time 30 -u marie:demo -X POST "$CLAIMS_URL/claims" -H 'Content-Type: application/json' -d "{
  \"policyNumber\": \"$POLICY\",
  \"incidentDate\": \"2026-11-20\",
  \"incidentType\": \"HAIL\",
  \"description\": \"Hail damaged the roof, the hood and the windscreen\",
  \"documentIds\": [\"DOC-EST-1001\", \"DOC-IMG-1001\", \"DOC-IMG-1002\", \"DOC-IMG-1003\"]
}" | jq -er .id) || fail "the claim was not registered"
echo "Claim $CLAIM_ID"

say "Waiting for the adjuster step"
wait_for "the claim did not reach AWAITING_ADJUSTER" claim_awaits_adjuster

say "Result"
COVERED=$(curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$CLAIM_ID" | jq -r .proposal.coverage.covered)
[ "$COVERED" = false ] || fail "the coverage of the claim is not denied (covered: $COVERED)"
echo "Coverage:"
curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$CLAIM_ID" | jq -r '.proposal.coverage.rationale'
REASONS=$(routing_reasons) || fail "the claim is not in the adjuster queue"
echo "Routing reasons:"
sed 's/^/  - /' <<<"$REASONS"
grep -q "coverage denied" <<<"$REASONS" || fail "the routing reasons do not hold a denied coverage"
pause

say "Putting $COVERAGE back on $POLICY"
restore
sql acme_policy "SELECT name FROM coverages WHERE policy_number = '$POLICY' ORDER BY name"
