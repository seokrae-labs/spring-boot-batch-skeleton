#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/.."

job_name=settlementJob
success_parameter=soldDate=2026-04-01
failure_parameter=soldDate=2026-01-01
fix_failure_sql="insert into transactions
  values ('SMOKE', 'M001', 'APPROVAL', 10000, timestamp with time zone '2026-01-01 10:00:00+09:00')"
stop_parameter=soldDate=2026-02-01
stop_step=settleTransactionsStep
fill_stop_sql="insert into transactions
  select 'STOP' || x, 'M001', 'APPROVAL', 10000, timestamp with time zone '2026-02-01 10:00:00+09:00'
  from system_range(1, 50000)"

jar="$PWD/build/libs/spring-boot-batch-skeleton.jar"
if [ ! -f "$jar" ]; then
  echo "FAIL $jar not found, run ./gradlew build first" >&2
  exit 1
fi
java_cmd="${JAVA_HOME:+$JAVA_HOME/bin/}java"
work=$(mktemp -d)
running_pid=""
trap 'if [ -n "$running_pid" ]; then kill -9 "$running_pid" 2> /dev/null || true; fi; rm -rf "$work"' EXIT
cd "$work"

report() {
  local expected=$1 actual=$2 reason=$3 label=$4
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

expect_exit() {
  local expected=$1 reason=$2 label=$3
  shift 3
  local actual=0
  "$java_cmd" -jar "$jar" "$@" > output.log 2>&1 || actual=$?
  report "$expected" "$actual" "$reason" "$label"
}

expect_stop() {
  local step=$1 reason=$2 label=$3
  shift 3
  local actual=0
  "$java_cmd" -jar "$jar" "$@" > output.log 2>&1 &
  running_pid=$!
  until grep -qF "Executing step: [$step]" output.log; do
    if ! kill -0 "$running_pid" 2> /dev/null; then
      echo "FAIL $label: the job ended before step $step" >&2
      tail -40 output.log >&2
      exit 1
    fi
    sleep 0.1
  done
  kill -TERM "$running_pid"
  wait "$running_pid" || actual=$?
  running_pid=""
  report 143 "$actual" "$reason" "$label"
}

job=--spring.batch.job.name=$job_name

expect_exit 1 'Table "BATCH_JOB_INSTANCE" not found' "creates no tables without the local profile" \
  "$job" "$success_parameter"
export SPRING_PROFILES_ACTIVE=local

expect_exit 1 "spring.batch.job.name is required" "rejects a missing job name" \
  "$success_parameter"
expect_exit 1 "No job found with name 'unknownJob'" "rejects an unknown job name" \
  --spring.batch.job.name=unknownJob "$success_parameter"
expect_exit 1 "InvalidJobParametersException" "rejects a missing job parameter" \
  "$job"
expect_exit 0 "status: [COMPLETED]" "completes the job" \
  "$job" "$success_parameter"
expect_exit 1 "JobInstanceAlreadyCompleteException" "rejects a completed execution" \
  "$job" "$success_parameter"
expect_exit 5 "status: [FAILED]" "reports a failed job" \
  "$job" "$failure_parameter"

failed_id=$(sed -n "s/.*\\[$job_name \\([0-9][0-9]*\\)\\].*/\\1/p" output.log | head -1)
if [ -z "$failed_id" ]; then
  echo "FAIL the log of the failed job does not show its execution id" >&2
  tail -40 output.log >&2
  exit 1
fi

expect_exit 1 "No job execution with id 999999" "rejects recovering an unknown execution" \
  recover 999999
expect_exit 1 "No job execution with id 999999" "rejects restarting an unknown execution" \
  restart 999999
expect_exit 1 "status is FAILED" "rejects recovering a finished execution" \
  recover "$failed_id"
expect_exit 5 "status: [FAILED]" "restarts a failed execution" \
  restart "$failed_id"

stuck_id=$(sed -n "s/.*\\[$job_name \\([0-9][0-9]*\\)\\].*/\\1/p" output.log | head -1)
unzip -oqj "$jar" 'BOOT-INF/lib/h2-*.jar' -d h2
run_sql() {
  "$java_cmd" -cp "h2/*" org.h2.tools.Shell -url "jdbc:h2:file:./data/$1" -user sa -password "" -sql "$2" > /dev/null
}
run_sql job-repository "
  update batch_job_execution set status = 'STARTED', end_time = null where job_execution_id = $stuck_id;
  update batch_step_execution set status = 'STARTED', end_time = null
  where job_execution_id = $stuck_id and status = 'FAILED'"

expect_exit 1 "JobExecutionAlreadyRunningException" "rejects a start while the execution is left STARTED" \
  "$job" "$failure_parameter"
expect_exit 5 "has not ended in job execution [$stuck_id]" "rejects an overlapping run with another parameter" \
  "$job" "$failure_parameter" run=2
expect_exit 0 "STARTED -> FAILED" "recovers a stuck execution" \
  recover "$stuck_id"
run_sql business "$fix_failure_sql"
expect_exit 0 "status: [COMPLETED]" "restarts the recovered execution" \
  restart "$stuck_id"

run_sql business "$fill_stop_sql"
expect_stop "$stop_step" "All running jobs ended before shutdown" "stops the job on SIGTERM" \
  "$job" "$stop_parameter"
expect_exit 0 "status: [COMPLETED]" "runs a stopped job again without recover" \
  "$job" "$stop_parameter"
