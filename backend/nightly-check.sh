#!/usr/bin/env bash
# Runs the source check once. Use this only if you schedule with system cron instead of the server's built-in job.
set -euo pipefail
cd "$(dirname "$0")"
export PATH="$HOME/.local/bin:/usr/local/bin:/opt/homebrew/bin:$PATH"
export GOOGLE_DRIVE_API_KEY="$(sed -n 's/^GOOGLE_DRIVE_API_KEY=//p' ../.env | tr -d ' \r"')"
exec java -jar build/libs/tripscout-backend-0.1.0-SNAPSHOT.jar --command=check-sources
