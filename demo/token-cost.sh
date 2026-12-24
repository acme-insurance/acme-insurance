#!/usr/bin/env bash
# Demo moment: "what did the hailstorm cost us in tokens, per agent?" Reads GET /usage/tokens on Claims, Pricing and
# CRM and prints one line per application, agent and model, then the totals.
#
# Usage: demo/token-cost.sh [--since <ISO instant>] [--input-price <EUR per million>] [--output-price <EUR per million>]
# --since defaults to one hour ago, for example 2026-11-20T09:00:00Z. Give both prices to get the cost of each line.
# Needs the Compose stack to be up (see demo/README.md), curl and jq.
# Environment: CLAIMS_URL, PRICING_URL, CRM_URL.
# Exit code: 0 when the three applications answer, 1 when one does not, 2 for a wrong option.
set -euo pipefail

CLAIMS_URL=${CLAIMS_URL:-http://localhost:8080}
PRICING_URL=${PRICING_URL:-http://localhost:8085}
CRM_URL=${CRM_URL:-http://localhost:8090}
SINCE=
INPUT_PRICE=
OUTPUT_PRICE=

usage() {
  echo "Usage: $0 [--since <ISO instant>] [--input-price <EUR per million>] [--output-price <EUR per million>]" >&2
  exit 2
}

is_price() {
  [[ "$1" =~ ^[0-9]+(\.[0-9]+)?$ ]]
}

while [ $# -gt 0 ]; do
  case "$1" in
    --since)
      [ $# -ge 2 ] && [[ "$2" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}(:[0-9]{2}(\.[0-9]+)?)?Z$ ]] || usage
      SINCE=$2; shift 2 ;;
    --input-price) [ $# -ge 2 ] && is_price "$2" || usage; INPUT_PRICE=$2; shift 2 ;;
    --output-price) [ $# -ge 2 ] && is_price "$2" || usage; OUTPUT_PRICE=$2; shift 2 ;;
    *) echo "Unknown argument: $1" >&2; usage ;;
  esac
done
if { [ -n "$INPUT_PRICE" ] && [ -z "$OUTPUT_PRICE" ]; } || { [ -z "$INPUT_PRICE" ] && [ -n "$OUTPUT_PRICE" ]; }; then
  echo "--input-price and --output-price go together" >&2
  usage
fi

command -v jq > /dev/null || { echo "FAILED: jq is not installed" >&2; exit 1; }

if [ -z "$SINCE" ]; then
  SINCE=$(date -u -d '1 hour ago' +%Y-%m-%dT%H:%M:%SZ 2> /dev/null || date -u -v-1H +%Y-%m-%dT%H:%M:%SZ)
fi
# The end of the window is excluded: a minute ahead takes the calls of this very second.
UNTIL=$(date -u -d '1 minute' +%Y-%m-%dT%H:%M:%SZ 2> /dev/null || date -u -v+1M +%Y-%m-%dT%H:%M:%SZ)

WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT

DOWN=()
n=0
for app in "Claims|$CLAIMS_URL" "Pricing|$PRICING_URL" "CRM|$CRM_URL"; do
  name=${app%%|*}
  url=${app#*|}
  n=$((n + 1))
  if curl -fsS --max-time 30 -G "$url/usage/tokens" --data-urlencode "from=$SINCE" --data-urlencode "to=$UNTIL" \
      2> "$WORK/error" | jq --arg app "$name" \
      '[.[] | {app: $app, agent, model: (.model // "-"), calls, input: .inputTokens, output: .outputTokens, unmetered: .callsWithoutUsage}]' \
      > "$WORK/rows.$n" 2>> "$WORK/error"; then
    :
  else
    echo "FAILED: $name did not answer at $url: $(tr '\n' ' ' < "$WORK/error")" >&2
    DOWN+=("$name")
  fi
done

if [ ${#DOWN[@]} -gt 0 ]; then
  echo "FAILED: no token usage from ${DOWN[*]}" >&2
  exit 1
fi

jq -rs --arg since "$SINCE" --arg ip "$INPUT_PRICE" --arg op "$OUTPUT_PRICE" '
  def pad($n): tostring | . + (" " * ([$n - length, 0] | max));
  def left($n): tostring | (" " * ([$n - length, 0] | max)) + .;
  # cents is a number of cents, maybe fractional: round it, then print it as euros.
  def euros: round as $c | "\($c / 100 | floor).\(($c % 100) | tostring | if length < 2 then "0" + . else . end)";
  ($ip != "") as $priced
  | def cents($in; $out): ($in * ($ip | tonumber) + $out * ($op | tonumber)) / 10000;
  add as $rows
  | "Token usage since \($since)",
    "",
    ("Application" | pad(12)) + ("Agent" | pad(18)) + ("Model" | pad(18)) + ("Calls" | left(8)) + ("Input" | left(12)) + ("Output" | left(12))
      + ("No usage" | left(10)) + (if $priced then ("EUR" | left(10)) else "" end),
    ($rows[] | (.app | pad(12)) + (.agent | pad(18)) + (.model | pad(18)) + (.calls | left(8)) + (.input | left(12)) + (.output | left(12))
      + (.unmetered | left(10)) + (if $priced then (cents(.input; .output) | euros | left(10)) else "" end)),
    ("Total" | pad(48)) + ($rows | map(.calls) | add // 0 | left(8)) + ($rows | map(.input) | add // 0 | left(12))
      + ($rows | map(.output) | add // 0 | left(12)) + ($rows | map(.unmetered) | add // 0 | left(10))
      + (if $priced then (cents($rows | map(.input) | add // 0; $rows | map(.output) | add // 0) | euros | left(10)) else "" end)
' "$WORK"/rows.*
