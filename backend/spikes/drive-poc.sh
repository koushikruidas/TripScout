#!/usr/bin/env bash
# M0 spike: Google Drive PoC. Usage: drive-poc.sh list <folderId> [pageSize] | get <fileId> <outFile>
# Reads GOOGLE_DRIVE_API_KEY from .env. The key goes in a header via stdin, never in the URL or argv.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
KEY="$(sed -n 's/^GOOGLE_DRIVE_API_KEY=//p' "$ROOT/.env" | tr -d ' \r"'"'")"
[ -n "$KEY" ] || { echo "GOOGLE_DRIVE_API_KEY is empty in .env" >&2; exit 1; }
API=https://www.googleapis.com/drive/v3/files
call() { printf 'header = "X-Goog-Api-Key: %s"\n' "$KEY" | curl -sS -m 60 -K - "$@"; }
case "${1:?list|get}" in
  list)
    token=""
    while :; do
      args=(-G "$API" --data-urlencode "q='$2' in parents and trashed=false"
            --data-urlencode "fields=nextPageToken,files(id,name,mimeType,size,md5Checksum,sha256Checksum,modifiedTime,resourceKey,capabilities/canDownload,shortcutDetails)"
            --data-urlencode "pageSize=${3:-100}" --data-urlencode "supportsAllDrives=true" --data-urlencode "includeItemsFromAllDrives=true")
      [ -n "$token" ] && args+=(--data-urlencode "pageToken=$token")
      page="$(call "${args[@]}")"
      if jq -e .error >/dev/null <<<"$page"; then jq -c '{error:{code:.error.code,message:.error.message,reason:.error.errors[0].reason}}' <<<"$page"; exit 2; fi
      jq -c '.files[]' <<<"$page"
      token="$(jq -r '.nextPageToken // empty' <<<"$page")"
      [ -n "$token" ] || break
    done ;;
  get)
    call -o "$3" -w '%{http_code}\n' "$API/$2?alt=media&supportsAllDrives=true" ;;
esac
