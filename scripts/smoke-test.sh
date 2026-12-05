#!/usr/bin/env bash
# End-to-end smoke test against a running Tally instance (dev profile).
#
#   ./mvnw spring-boot:run          # in another terminal
#   scripts/smoke-test.sh [base-url]
#
# Exits non-zero on the first unexpected response.
set -euo pipefail

BASE="${1:-http://localhost:8080}"
API="$BASE/api/v1"
JSON='Content-Type: application/json'
pass=0

# Extract a top-level string field from a JSON object without extra tooling.
field() { sed -n "s/.*\"$1\":\"\([^\"]*\)\".*/\1/p"; }

expect() { # expect <description> <expected-status> <actual-status>
    if [[ "$2" != "$3" ]]; then
        echo "FAIL  $1: expected HTTP $2, got $3" >&2
        exit 1
    fi
    pass=$((pass + 1))
    echo "ok    $1 ($3)"
}

request() { # request <method> <url> <token> [idempotency-key] [body] -> sets STATUS, BODY, HEADERS
    local method=$1 url=$2 token=$3 key=${4:-} body=${5:-}
    local args=(-s -X "$method" "$url" -H "$JSON" -D /tmp/tally-smoke-headers -o /tmp/tally-smoke-body -w '%{http_code}')
    [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
    [[ -n "$key" ]] && args+=(-H "Idempotency-Key: $key")
    [[ -n "$body" ]] && args+=(-d "$body")
    STATUS=$(curl "${args[@]}")
    BODY=$(cat /tmp/tally-smoke-body)
    HEADERS=$(cat /tmp/tally-smoke-headers)
}

token() {
    request POST "$API/auth/token" "" "" "{\"username\":\"$1\",\"password\":\"$1-demo-pass\"}"
    expect "token for $1" 200 "$STATUS" >&2
    echo "$BODY" | field accessToken
}

run_id=$(date +%s)

request GET "$BASE/actuator/health" ""
expect "health" 200 "$STATUS"

ALICE=$(token alice)
BOB=$(token bob)
ADMIN=$(token admin)

request POST "$API/accounts" "$ALICE" "" '{"currency":"USD"}'
expect "alice opens USD account" 201 "$STATUS"
A=$(echo "$BODY" | field id)

request POST "$API/accounts" "$BOB" "" '{"currency":"USD"}'
expect "bob opens USD account" 201 "$STATUS"
B=$(echo "$BODY" | field id)

request POST "$API/accounts/$A/deposits" "$ADMIN" "dep-$run_id" '{"amount":100,"reference":"payroll"}'
expect "admin deposits 100.00" 201 "$STATUS"

transfer="{\"sourceAccountId\":\"$A\",\"targetAccountId\":\"$B\",\"amount\":\"42.50\",\"currency\":\"USD\",\"reference\":\"rent\"}"
request POST "$API/transfers" "$ALICE" "rent-$run_id" "$transfer"
expect "alice -> bob 42.50" 201 "$STATUS"
request POST "$API/transfers" "$ALICE" "rent-$run_id" "$transfer"
expect "retry with same key is replayed" 200 "$STATUS"
grep -qi '^Idempotent-Replayed: true' <<<"$HEADERS" || { echo "FAIL  missing Idempotent-Replayed header" >&2; exit 1; }

request POST "$API/transfers" "$ALICE" "big-$run_id" \
    "{\"sourceAccountId\":\"$A\",\"targetAccountId\":\"$B\",\"amount\":\"1000\",\"currency\":\"USD\"}"
expect "overdraft rejected" 422 "$STATUS"
echo "      problem type: $(echo "$BODY" | field type)"

request POST "$API/transfers" "$BOB" "steal-$run_id" \
    "{\"sourceAccountId\":\"$A\",\"targetAccountId\":\"$B\",\"amount\":\"1\",\"currency\":\"USD\"}"
expect "bob cannot spend alice's money" 403 "$STATUS"

request GET "$API/accounts/$A" "$ALICE"
expect "alice reads balance" 200 "$STATUS"
balance=$(echo "$BODY" | field balance)
[[ "$balance" == "57.50" ]] || { echo "FAIL  expected balance 57.50, got $balance" >&2; exit 1; }
echo "      alice balance: $balance"

request GET "$API/accounts/$A/entries" "$ALICE"
expect "alice statement" 200 "$STATUS"

request GET "$BASE/actuator/prometheus" "$ADMIN"
expect "prometheus (admin)" 200 "$STATUS"
grep -E '^tally_transfers_seconds_count' <<<"$BODY" | sed 's/^/      /'

echo "smoke test passed: $pass checks"
