#!/usr/bin/env bash
# Submits N jobs through app1, then prints the dashboard summary every 2s.
# Usage: ./scripts/load-test.sh 500
set -euo pipefail
BASE=${BASE:-http://localhost:8080}
N=${1:-200}
EMAIL="load-$(date +%s)@example.com"

TOKEN=$(curl -s -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"password123\"}" | sed -E 's/.*"token":"([^"]+)".*/\1/')

for i in $(seq 1 "$N"); do
  curl -s -o /dev/null -X POST "$BASE/api/jobs" \
    -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
    -d "{\"type\":\"SEND_EMAIL\",\"priority\":$(( (i % 10) + 1 )),\"payload\":{\"to\":\"user$i@example.com\"}}" &
  if (( i % 20 == 0 )); then wait; fi
done
wait
echo "Submitted $N jobs as $EMAIL. Watching summary (Ctrl+C to stop)..."
for _ in $(seq 1 60); do
  curl -s "$BASE/api/dashboard/summary" -H "Authorization: Bearer $TOKEN"; echo
  sleep 2
done
