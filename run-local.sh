#!/usr/bin/env bash
# Starts the database, the API (127.0.0.1:8080) and the website (127.0.0.1:3000). Ctrl+C stops the API and website.
set -euo pipefail
cd "$(dirname "$0")"
docker compose -f deploy/docker-compose.yml up -d --wait
(cd backend && ./mvnw -q -B -DskipTests package)
[ -d web/node_modules ] || (cd web && npm install --no-audit --no-fund)
# The nightly source check is off for local viewing, so nothing contacts operator sites. Set to true to enable it.
(cd backend && TRIPSCOUT_CHECK_ENABLED="${TRIPSCOUT_CHECK_ENABLED:-false}" exec java -jar target/tripscout-backend-0.1.0-SNAPSHOT.jar) &
api=$!
trap 'kill $api 2>/dev/null || true' EXIT
cd web && npm run dev
