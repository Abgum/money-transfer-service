#!/usr/bin/env bash
# Proves the project's four claims on the running system. First: docker compose up -d --build --wait
# Requires: curl, jq, docker
set -euo pipefail
cd "$(dirname "$0")/.."

API=http://localhost:18080/api/v1
KEYCLOAK=http://localhost:18081/realms/bank/protocol/openid-connect/token
AYSE_ACCOUNT=a0000000-0000-4000-8000-000000000101
AYSE_IBAN=TR969999900000000000000101
MEHMET_ACCOUNT=b0000000-0000-4000-8000-000000000101
MEHMET_IBAN=TR159999900000000000000201

title() { printf '\n\033[1m%s\033[0m\n' "$1"; }
fail() { echo "UNEXPECTED RESULT: $1" >&2; exit 1; }

token() {
  curl -sf --max-time 10 "$KEYCLOAK" -d grant_type=password -d client_id=transfer-cli -d "username=$1" -d password=demo123 |
    jq -r .access_token
}

# transfer <token> <sender account> <recipient IBAN> <amount> <idempotency key>
transfer() {
  curl -s --max-time 30 -X POST "$API/transfers" -H "Authorization: Bearer $1" -H "Idempotency-Key: $5" \
    -H 'Content-Type: application/json' \
    -d "{\"fromAccountId\":\"$2\",\"toIban\":\"$3\",\"amount\":$4,\"currency\":\"TRY\",\"description\":\"demo\"}"
}
export -f transfer
export API

balance() { curl -sf --max-time 10 "$API/accounts/$2" -H "Authorization: Bearer $1" | jq -r .balance; }

sql() { docker compose exec -T postgres psql -U money_transfer -d money_transfer -tAc "$1"; }

AYSE=$(token ayse)
MEHMET=$(token mehmet)
OPERATOR=$(token operator)

title "1. The same request sent twice moves the money once"
before=$(balance "$AYSE" $AYSE_ACCOUNT)
key="demo-$(uuidgen)"
first=$(transfer "$AYSE" $AYSE_ACCOUNT $MEHMET_IBAN 100 "$key" | jq -r .id)
second=$(transfer "$AYSE" $AYSE_ACCOUNT $MEHMET_IBAN 100 "$key" | jq -r .id)
after=$(balance "$AYSE" $AYSE_ACCOUNT)
echo "first response:  $first"
echo "second response: $second"
echo "Ayşe's balance: $before -> $after"
[ "$first" = "$second" ] || fail "two different transfers were created"
[ "$(jq -n "$before - $after")" = 100 ] || fail "the balance should have dropped by 100"

title "2. 100 simultaneous transfers, but only enough money for 50"
before=$(balance "$MEHMET" $MEHMET_ACCOUNT)
amount=$(jq -n "$before / 50")
echo "Mehmet has $before TRY, each request sends $amount TRY"
race_one() { transfer "$MEHMET" "$MEHMET_ACCOUNT" "$AYSE_IBAN" "$amount" "race-$1-$key" | jq -r '.code // "ACCEPTED"'; }
export -f race_one
export MEHMET MEHMET_ACCOUNT AYSE_IBAN amount key
seq 100 | xargs -P 100 -n 1 bash -c 'race_one "$0"' | sort | uniq -c
after=$(balance "$MEHMET" $MEHMET_ACCOUNT)
echo "Mehmet's balance: $before -> $after"
[ "$(jq -n "$after == 0")" = true ] || fail "the balance should be exactly zero"

title "3. With the notification provider down, money still moves and the notification arrives later"
echo "waiting for the previous step's notifications to finish..."
for _ in $(seq 60); do
  waiting=$(sql "SELECT (SELECT count(*) FROM outbox_events WHERE published_at IS NULL)
                      + (SELECT count(*) FROM transfers t WHERE transfer_type = 'TRANSFER' AND
                         (SELECT count(*) FROM notifications n WHERE n.transfer_id = t.id AND status = 'SENT') < 4)")
  [ "$waiting" = 0 ] && break
  sleep 1
done
docker compose stop notification-provider >/dev/null 2>&1
trap 'docker compose start notification-provider >/dev/null 2>&1' EXIT
id=$(transfer "$AYSE" $AYSE_ACCOUNT $MEHMET_IBAN 50 "outage-$key" | jq -r .id)
echo "provider is down, transfer created: $id"
for _ in $(seq 60); do
  state=$(sql "SELECT status || ' x' || count(*) || ', total attempts ' || sum(attempts)
               FROM notifications WHERE transfer_id = '$id' GROUP BY status HAVING sum(attempts) >= 4")
  [ -n "$state" ] && break
  sleep 1
done
echo "notifications: $state"
docker compose start notification-provider >/dev/null 2>&1
echo "provider is back, waiting..."
for _ in $(seq 60); do
  sent=$(sql "SELECT count(*) FROM notifications WHERE transfer_id = '$id' AND status = 'SENT'")
  [ "$sent" = 4 ] && break
  sleep 2
done
echo "notifications sent: $sent / 4"
[ "$sent" = 4 ] || fail "all notifications should have been sent"

title "4. Every balance matches the ledger"
report=$(curl -sf --max-time 10 "$API/ops/reconciliation" -H "Authorization: Bearer $OPERATOR")
echo "$report"
[ "$(jq .consistent <<<"$report")" = true ] || fail "reconciliation found a mismatch"

printf '\nEverything behaved as expected.\n'
