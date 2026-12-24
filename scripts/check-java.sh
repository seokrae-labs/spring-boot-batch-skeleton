#!/usr/bin/env bash
set -uo pipefail

input=$(cat)

if ! command -v jq >/dev/null 2>&1; then
  echo "check-java.sh: jq is not installed, the edit check did not run" >&2
  exit 1
fi

file=$(printf '%s' "$input" | jq -r '.tool_input.file_path // empty')

case "$file" in
  *.java) ;;
  *) exit 0 ;;
esac

root=$(cd "$(dirname "$0")/.." && pwd -P)
directory=$(cd "$(dirname "$file")" 2>/dev/null && pwd -P) || exit 0

case "$directory/" in
  "$root"/src/*) ;;
  *) exit 0 ;;
esac

"$root/scripts/check-imports.sh" >&2 || exit 2

if ! output=$(cd "$root" && ./gradlew --console=plain test --tests '*.ArchitectureTest' 2>&1); then
  printf '%s\n' "$output" | grep -vE '^[[:space:]]+at | INFO .*\[ionShutdownHook\]' | head -80 >&2
  echo "check-java.sh: compile or architecture check failed (AGENTS.md)" >&2
  exit 2
fi

exit 0
