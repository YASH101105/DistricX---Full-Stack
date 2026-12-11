#!/bin/sh
set -eu
api=${API_URL:-http://127.0.0.1:8080}
web=${WEB_URL:-http://127.0.0.1:5173}
check_health() {
    body=$(curl --fail --silent --show-error --max-time 10 "$1")
    node -e 'if (JSON.parse(process.argv[1]).status !== "UP") process.exit(1)' "$body"
}
check_health "$api/api/v1/health"
check_health "$api/actuator/health"
check_health "$web/api/v1/health"
curl -fsS --max-time 10 "$web/" | grep -q '<div id="root">'
echo "API, database, Actuator and frontend proxy passed."
