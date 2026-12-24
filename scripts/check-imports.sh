#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
source_dir="$root/src/main/java"

application=$(grep -rlE '^@SpringBootApplication' "$source_dir" || true)
base=""
if [ -n "$application" ]; then
  base=$(sed -n 's/^package \([A-Za-z0-9_.]*\);.*/\1/p' "${application%%$'\n'*}")
fi
if [ -z "$base" ]; then
  echo "check-imports.sh: no @SpringBootApplication class in $source_dir, cannot find the root package" >&2
  exit 1
fi

find "$source_dir" -name '*.java' -exec awk -v base="$base" '
  function report(rule) {
    printf "%s:%d: %s: %s\n", FILENAME, FNR, rule, target
    failed = 1
  }
  FNR == 1 { domain = ""; layer = "" }
  $1 == "package" {
    name = $2
    sub(/;.*/, "", name)
    if (index(name, base ".") == 1) {
      split(substr(name, length(base) + 2), part, ".")
      domain = part[1]
      layer = part[2]
      if (domain != "shared" && layer != "domain" && layer != "job" && layer != "infrastructure") {
        target = name
        report("a domain class must be in the domain, job, or infrastructure package")
      }
    }
  }
  $1 == "import" {
    target = ($2 == "static") ? $3 : $2
    sub(/;.*/, "", target)
    other = ""
    otherLayer = ""
    if (index(target, base ".") == 1) {
      count = split(substr(target, length(base) + 2), part, ".")
      if (count > 1) {
        other = part[1]
        otherLayer = part[2]
      }
    }
    if (layer == "domain") {
      standard = index(target, "java.") == 1 && index(target, "java.sql.") != 1
      if (!standard && otherLayer != "domain") {
        report("domain may import only domain packages and java.*, except java.sql")
      }
    }
    if (other != "" && other != "shared" && other != domain) {
      if (domain == "" || domain == "shared") {
        report("application and shared code must not import a domain")
      } else {
        report("a domain must not import another domain")
      }
    }
    if (layer == "job" && otherLayer == "infrastructure") {
      report("job must not import infrastructure")
    }
    if (layer == "infrastructure" && otherLayer == "job") {
      report("infrastructure must not import job")
    }
  }
  END { exit failed }
' {} +
