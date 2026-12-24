#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

jar="$PWD/build/libs/spring-boot-batch-skeleton.jar"
if [ ! -f "$jar" ]; then
  echo "FAIL $jar not found, run ./gradlew build first" >&2
  exit 1
fi
java_cmd="${JAVA_HOME:+$JAVA_HOME/bin/}java"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cd "$work"

expect_exit() {
  local expected=$1 reason=$2 label=$3
  shift 3
  local actual=0
  "$java_cmd" -jar "$jar" "$@" > output.log 2>&1 || actual=$?
  if [ "$actual" -ne "$expected" ]; then
    echo "FAIL $label: expected exit $expected, got $actual" >&2
    tail -40 output.log >&2
    exit 1
  fi
  if ! grep -qF -- "$reason" output.log; then
    echo "FAIL $label: exit $actual, but the log does not contain '$reason'" >&2
    tail -40 output.log >&2
    exit 1
  fi
  echo "ok   $label (exit $actual)"
}

job=--spring.batch.job.name=settlementJob

expect_exit 1 "spring.batch.job.name is required" "rejects a missing job name" \
  soldDate=2026-04-01
expect_exit 1 "No job found with name 'unknownJob'" "rejects an unknown job name" \
  --spring.batch.job.name=unknownJob soldDate=2026-04-01
expect_exit 1 "InvalidJobParametersException" "rejects a missing job parameter" \
  "$job"
expect_exit 0 "status: [COMPLETED]" "completes the job" \
  "$job" soldDate=2026-04-01
expect_exit 1 "JobInstanceAlreadyCompleteException" "rejects a completed execution" \
  "$job" soldDate=2026-04-01
expect_exit 5 "status: [FAILED]" "reports a failed job" \
  "$job" soldDate=2026-01-01
