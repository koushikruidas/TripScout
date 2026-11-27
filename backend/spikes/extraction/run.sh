#!/usr/bin/env bash
# M0 spike: extract one brochure with the local Claude Code CLI (headless, no tools, no project context).
# Usage: run.sh <pdf> <pdfbox-jar> <outDir>
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; slug="$(basename "$1" .pdf)"; out="$(mkdir -p "$3" && cd "$3" && pwd)"
empty="$(mktemp -d)"
pages=2
{ echo "<document>"; for p in $(seq 1 $pages); do echo "<page n=\"$p\">"
  java -jar "$2" export:text -i "$1" -startPage $p -endPage $p -console 2>/dev/null | tee "$out/$slug-p$p.txt"
  echo "</page>"; done; echo "</document>"; } > "$out/$slug.input.txt"
cd "$empty"
claude -p --model claude-sonnet-5-5 --tools "" --strict-mcp-config --setting-sources "" --disable-slash-commands \
  --no-session-persistence --system-prompt "$(cat "$HERE/system-prompt-v0.txt")" \
  --json-schema "$(cat "$HERE/schema-v0.json")" --output-format json < "$out/$slug.input.txt" > "$out/$slug.result.json"
