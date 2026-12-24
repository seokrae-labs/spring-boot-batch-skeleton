#!/usr/bin/env bash
set -uo pipefail

cat >/dev/null

root=$(cd "$(dirname "$0")/.." && pwd -P)

"$root/scripts/check-imports.sh" >&2 || exit 2

if ! output=$(cd "$root" && ./gradlew --console=plain test 2>&1); then
  printf '%s\n' "$output" | grep -vE '^[[:space:]]+at | INFO .*\[ionShutdownHook\]' | tail -80 >&2
  echo "run-tests.sh: tests failed, fix them before finishing (AGENTS.md)" >&2
  exit 2
fi

exit 0
