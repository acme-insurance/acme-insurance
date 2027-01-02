#!/usr/bin/env bash
# Demo moment 1: the bank rejects Marie's payment, the garage gives the right IBAN, and the claim is paid once.
#
# Usage: demo/bank-rejection.sh [--no-pause]
# Needs the Compose stack to be up with ACME_PAYMENTS_FAKE_INVALID_IBAN_POLICIES=CAR-2024-0042 (see demo/README.md),
# curl and jq.
# Environment: CLAIMS_URL, ACME_DEMO_TIMEOUT_SECONDS (seconds per wait, default 120).
set -euo pipefail

CLAIMS_URL=${CLAIMS_URL:-http://localhost:8080}
TIMEOUT=${ACME_DEMO_TIMEOUT_SECONDS:-120}
VARIABLE=ACME_PAYMENTS_FAKE_INVALID_IBAN_POLICIES
POLICY=CAR-2024-0042
# A French test IBAN with a valid check digit.
IBAN="FR7630006000011234567890189"
PAUSE=true

for arg in "$@"; do
  case "$arg" in
    --no-pause) PAUSE=false ;;
    *) echo "Unknown argument: $arg. Usage: $0 [--no-pause]" >&2; exit 2 ;;
  esac
done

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

claim_status() {
  curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$CLAIM_ID" | jq -r .status
}

# wait_for_status <status>: waits until the claim has the status. For PAYMENT_REJECTED, a claim that becomes PAID
# stops the wait at once: the fake bank did not reject the payment.
wait_for_status() {
  local wanted=$1 status=""
  local deadline=$((SECONDS + TIMEOUT))
  while true; do
    status=$(claim_status 2>/dev/null) || status=""
    if [ "$status" = "$wanted" ]; then
      return 0
    fi
    if [ "$wanted" = PAYMENT_REJECTED ] && [ "$status" = PAID ]; then
      fail "the claim became PAID without a rejection. Start the stack with $VARIABLE=$POLICY (see demo/README.md)."
    fi
    if [ "$SECONDS" -ge "$deadline" ]; then
      if [ "$wanted" = PAYMENT_REJECTED ]; then
        fail "the claim did not reach $wanted within ${TIMEOUT}s (last status: ${status:-unknown}). A possible cause: the stack runs without $VARIABLE=$POLICY."
      fi
      fail "the claim did not reach $wanted within ${TIMEOUT}s (last status: ${status:-unknown})"
    fi
    sleep 1
  done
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
wait_for_status AWAITING_ADJUSTER
echo "Status: AWAITING_ADJUSTER"
pause

say "The adjuster approves 4,800.00 EUR"
curl -fsS --max-time 30 -u dupont:demo -X POST "$CLAIMS_URL/claims/$CLAIM_ID/decision" -H 'Content-Type: application/json' \
  -d '{"outcome": "APPROVED", "amount": "4800.00", "adjuster": "j.dupont", "rationale": "The repair estimate is fair."}' \
  >/dev/null || fail "the approval was not accepted"
echo "Approval answered."

say "Waiting for the bank's answer"
wait_for_status PAYMENT_REJECTED
echo "Status: PAYMENT_REJECTED"
pause

say "The garage gives the right IBAN"
curl -fsS --max-time 30 -u marie:demo -X POST "$CLAIMS_URL/claims/$CLAIM_ID/payment/iban" -H 'Content-Type: application/json' \
  -d "{\"iban\": \"$IBAN\"}" >/dev/null || fail "the corrected IBAN was not accepted"
echo "IBAN sent."

say "Waiting for PAID"
wait_for_status PAID
echo "Status: PAID"

say "Payments of the claim"
curl -fsS --max-time 10 -u marie:demo "$CLAIMS_URL/claims/$CLAIM_ID/payments" \
  | jq -r '.[] | "\(.status)\t\(.amount) \(.currency)\t\(.rejectionReason // "-")"' \
  || fail "the payments could not be read"
