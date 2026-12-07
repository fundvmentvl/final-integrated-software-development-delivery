#!/usr/bin/env bash
# Exercise the deployed application. Credentials are never echoed.
set -euo pipefail
cd "$(dirname "$0")/.."
BASE=${1:-http://localhost:8083}
KEY=${RESERVATION_API_KEY:-}
if [[ -z "$KEY" && -f .env ]]; then KEY=$(sed -n 's/^RESERVATION_API_KEY=//p' .env); fi
[[ -n "$KEY" ]] || { echo 'Set RESERVATION_API_KEY or create the ignored .env file.' >&2; exit 1; }
TMP=$(mktemp -d)
BOOKING=''; FIRST=''; SECOND=''
cleanup() {
  # Remove any remaining test queue entries before cancelling test bookings.
  for id in "$FIRST" "$SECOND"; do
    [[ -z "$id" ]] || curl -sS --max-time 5 -X DELETE -H "X-API-Key: $KEY" "$BASE/api/waitlist/$id" >/dev/null || true
  done
  if [[ -n "$BOOKING" ]]; then
    curl -sS --max-time 5 -X DELETE -H "X-API-Key: $KEY" "$BASE/api/reservations/$BOOKING" >/dev/null || true
  fi
  rm -rf "$TMP"
}
trap cleanup EXIT
request() {
  local method=$1 path=$2 expected=$3 payload=${4:-} code
  if [[ -n "$payload" ]]; then
    code=$(curl -sS --max-time 10 -o "$TMP/body" -w '%{http_code}' -X "$method" -H "X-API-Key: $KEY" -H 'Content-Type: application/json' -d "$payload" "$BASE$path")
  else
    code=$(curl -sS --max-time 10 -o "$TMP/body" -w '%{http_code}' -X "$method" -H "X-API-Key: $KEY" "$BASE$path")
  fi
  echo "$method $path => HTTP $code"
  [[ "$code" == "$expected" ]] || { cat "$TMP/body"; exit 1; }
  if [[ -s "$TMP/body" ]]; then jq . "$TMP/body"; fi
}
echo "Waitlist verification $(date -u +%FT%TZ)"
request GET /api/release 200
EXPECTED_RELEASE=${EXPECTED_RELEASE:-$(sed -n 's/^app.release=//p' src/main/resources/application.properties)}
jq -e --arg release "$EXPECTED_RELEASE" '.release==$release' "$TMP/body" >/dev/null
unauthorized=$(curl -sS --max-time 10 -o "$TMP/unauthorized" -w '%{http_code}' "$BASE/api/reservations")
echo "GET /api/reservations without API key => HTTP $unauthorized"
[[ "$unauthorized" == 401 ]]
request GET /api/appointments 200
SLOT=$(jq -er '.[0].id' "$TMP/body")
request POST /api/reservations 201 "$(jq -nc --arg slot "$SLOT" '{slotId:$slot,customerName:"Demo Original"}')"
BOOKING=$(jq -er .id "$TMP/body")
request POST /api/waitlist 201 "$(jq -nc --arg slot "$SLOT" '{slotId:$slot,customerName:"Demo First"}')"
FIRST=$(jq -er .id "$TMP/body")
request POST /api/waitlist 201 "$(jq -nc --arg slot "$SLOT" '{slotId:$slot,customerName:"Demo Second"}')"
SECOND=$(jq -er .id "$TMP/body")
if [[ "$EXPECTED_RELEASE" == 3.1.0 ]]; then
  request GET "/api/waitlist/summary?slotId=$SLOT" 200
  jq -e --arg id "$FIRST" '.queuedCount==2 and .nextWaiterId==$id' "$TMP/body" >/dev/null
else
  request GET "/api/waitlist/summary?slotId=$SLOT" 405
fi
request POST /api/waitlist 409 "$(jq -nc --arg slot "$SLOT" '{slotId:$slot,customerName:"demo first"}')"
request DELETE "/api/reservations/$BOOKING" 204
BOOKING=''
request GET /api/reservations 200
BOOKING=$(jq -er --arg slot "$SLOT" '.[]|select(.appointmentSlotId==$slot and .customerName=="Demo First")|.id' "$TMP/body")
request GET "/api/waitlist?slotId=$SLOT" 200
jq -e 'length==1 and .[0].customerName=="Demo Second"' "$TMP/body" >/dev/null
if [[ "$EXPECTED_RELEASE" == 3.1.0 ]]; then
  request GET "/api/waitlist/summary?slotId=$SLOT" 200
  jq -e --arg id "$SECOND" '.queuedCount==1 and .nextWaiterId==$id' "$TMP/body" >/dev/null
fi
for attempt in $(seq 1 30); do
  curl -sS --max-time 5 -H "X-API-Key: $KEY" "$BASE/api/notifications" > "$TMP/notices"
  if jq -e --arg id "$BOOKING" 'any(.[]; .reservationId==$id and .type=="SIMULATED_PROMOTION_NOTICE")' "$TMP/notices" >/dev/null; then break; fi
  sleep 0.1
done
jq -e --arg id "$BOOKING" 'any(.[]; .reservationId==$id and .type=="SIMULATED_PROMOTION_NOTICE")' "$TMP/notices" >/dev/null
echo 'Asynchronous promotion processing:'
jq --arg id "$BOOKING" '.[]|select(.reservationId==$id)' "$TMP/notices"
request DELETE "/api/waitlist/$SECOND" 204
SECOND=''; FIRST=''
request DELETE "/api/reservations/$BOOKING" 204
BOOKING=''
request GET /api/appointments 200
jq -e --arg slot "$SLOT" 'any(.[]; .id==$slot)' "$TMP/body" >/dev/null
echo 'WAITLIST CHECKS PASSED: FIFO promotion, duplicate rejection, API-key enforcement, notice processing and cleanup.'
