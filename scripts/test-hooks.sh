#!/usr/bin/env bash
set -euo pipefail

repository=$(cd "$(dirname "$0")/.." && pwd -P)
work=$(cd "$(mktemp -d)" && pwd -P)
trap 'rm -rf "$work"' EXIT

tree="$work/tree"
mkdir -p "$tree"
(cd "$repository" && git ls-files -z --cached --others --exclude-standard \
  | while IFS= read -r -d '' file; do
    if [ -e "$file" ]; then printf '%s\0' "$file"; fi
  done | tar --null -T - -cf -) | tar -xf - -C "$tree"

application=$(grep -rlE '^@SpringBootApplication' "$tree/src/main/java")
base=$(sed -n 's/^package \([A-Za-z0-9_.]*\);.*/\1/p' "$application")
main_dir="$(dirname "$application")"
test_dir="$tree/src/test/java/${base//.//}"
probe="$main_dir/hookcheck"

report() {
  local expected=$1 actual=$2 reason=$3 label=$4
  if [ "$actual" -ne "$expected" ]; then
    echo "FAIL $label: expected exit $expected, got $actual" >&2
    cat "$work/output.log" >&2
    exit 1
  fi
  if [ -n "$reason" ] && ! grep -qF -- "$reason" "$work/output.log"; then
    echo "FAIL $label: exit $actual, but the output does not contain '$reason'" >&2
    cat "$work/output.log" >&2
    exit 1
  fi
  echo "ok   $label (exit $actual)"
  if [ -n "$reason" ]; then
    grep -F -m 1 -- "$reason" "$work/output.log" | sed "s|$tree/||; s/^/     /"
  fi
}

expect_edit() {
  local expected=$1 reason=$2 label=$3 file=$4
  local actual=0
  printf '{"tool_input":{"file_path":"%s"}}' "$file" \
    | "$tree/scripts/check-java.sh" > "$work/output.log" 2>&1 || actual=$?
  report "$expected" "$actual" "$reason" "$label"
}

expect_stop() {
  local expected=$1 reason=$2 label=$3
  local actual=0
  printf '{}' | "$tree/scripts/run-tests.sh" > "$work/output.log" 2>&1 || actual=$?
  report "$expected" "$actual" "$reason" "$label"
}

expect_imports() {
  local expected=$1 reason=$2 label=$3
  local actual=0
  "$tree/scripts/check-imports.sh" > "$work/output.log" 2>&1 || actual=$?
  report "$expected" "$actual" "$reason" "$label"
}

expect_test() {
  local test=$1 expected=$2 reason=$3 label=$4
  local actual=0
  (cd "$tree" && ./gradlew --console=plain test --tests "*.$test") \
    > "$work/output.log" 2>&1 || actual=$?
  report "$expected" "$actual" "$reason" "$label"
}

java_file() {
  local package=$1 name=$2
  shift 2
  local directory="$main_dir/${package//.//}"
  mkdir -p "$directory"
  printf '%s\n' "package $base.$package;" "$@" > "$directory/$name.java"
}

catalog_file() {
  local domain=$1
  shift
  {
    printf '## 모델\n\n'
    printf '| \140%s\140 | - |\n' "$@"
  } > "$tree/docs/$domain.md"
}

reset_probe() {
  rm -rf "$probe" "$main_dir/hookother" "$main_dir/shared/HookShared.java"
}

expect_edit 0 "" "edit: clean Java file passes" "$application"
expect_edit 0 "" "edit: non-Java file is skipped" "$tree/README.md"
expect_edit 0 "" "edit: Java file outside the repository is skipped" "$work/Outside.java"
expect_stop 0 "" "stop: current tree passes"

java_file hookcheck.domain HookSql 'import java.sql.Connection;' 'class HookSql { Connection c; }'
expect_imports 1 "domain may import only domain packages and java.*, except java.sql" "imports: java.sql in domain"
reset_probe

java_file hookcheck.domain HookConstant \
  'import org.springframework.core.Ordered;' 'class HookConstant { int order = Ordered.LOWEST_PRECEDENCE; }'
expect_imports 1 "domain may import only domain packages" "imports: framework constant in domain"
expect_edit 2 "domain may import only domain packages" "edit: framework constant in domain" \
  "$probe/domain/HookConstant.java"
expect_stop 2 "domain may import only domain packages" "stop: framework constant in domain"
reset_probe

java_file hookcheck.infrastructure HookStore 'public class HookStore { public static final int SIZE = 1; }'
java_file hookcheck.job HookStep \
  "import static $base.hookcheck.infrastructure.HookStore.SIZE;" 'class HookStep { int size = SIZE; }'
expect_imports 1 "job must not import infrastructure" "imports: job uses an infrastructure constant"
reset_probe

java_file hookcheck.infrastructure HookStore "import $base.hookcheck.job.HookStep;" 'class HookStore {}'
expect_imports 1 "infrastructure must not import job" "imports: infrastructure uses job"
reset_probe

java_file shared HookShared "import $base.hookcheck.domain.HookRule;" 'class HookShared {}'
expect_imports 1 "application and shared code must not import a domain" "imports: shared uses a domain"
reset_probe

java_file hookcheck.domain HookRule "import $base.hookother.domain.OtherRule;" 'class HookRule {}'
expect_imports 1 "a domain must not import another domain" "imports: domain uses another domain"
reset_probe

java_file hookcheck HookLoose 'class HookLoose {}'
expect_imports 1 "a domain class must be in the domain, job, or infrastructure package" \
  "imports: class directly in a domain package"
reset_probe

java_file hookcheck.support HookHelper 'class HookHelper {}'
expect_imports 1 "a domain class must be in the domain, job, or infrastructure package" "imports: class outside the layers"
expect_test ArchitectureTest 1 "should reside in any package" "test: ArchUnit layer rule"
reset_probe

java_file hookcheck.group.domain HookNested 'class HookNested {}'
expect_imports 1 "a domain class must be in the domain, job, or infrastructure package" "imports: domain nested in a group"
expect_test ArchitectureTest 1 "should reside in any package" "test: ArchUnit layer rule on a nested domain"
reset_probe

java_file hookcheck.domain.model HookModel 'class HookModel {}'
expect_imports 0 "" "imports: package below a layer passes"
expect_test ArchitectureTest 0 "" "test: package below a layer passes"
reset_probe

java_file hookcheck.domain HookRule 'class HookRule {}'
expect_test DomainCatalogTest 1 "docs/hookcheck.md: the model table does not list HookRule" "test: domain type without a catalog"
catalog_file hookcheck HookRule HookGone
expect_test DomainCatalogTest 1 "lists HookGone, but hookcheck.domain does not have it" "test: catalog lists a missing type"
catalog_file hookcheck HookRule
expect_test DomainCatalogTest 0 "" "test: catalog matches the domain"
rm "$tree/docs/hookcheck.md"
reset_probe

java_file hookcheck.domain HookBroken 'class HookBroken { Missing value; }'
expect_edit 2 "cannot find symbol" "edit: compile error" "$probe/domain/HookBroken.java"
reset_probe

java_file hookcheck.domain HookLogger 'class HookLogger { org.slf4j.Logger logger; }'
expect_edit 2 "domain..' should only depend on classes" "edit: ArchUnit domain rule" \
  "$probe/domain/HookLogger.java"
reset_probe

java_file hookcheck.infrastructure HookStore 'public class HookStore {}'
java_file hookcheck.job HookStep "class HookStep { $base.hookcheck.infrastructure.HookStore store; }"
expect_edit 2 "job..' should depend on classes that reside in a package" "edit: ArchUnit job rule" \
  "$probe/job/HookStep.java"
reset_probe

java_file hookcheck.job HookStep 'public class HookStep {}'
java_file hookcheck.infrastructure HookStore "class HookStore { $base.hookcheck.job.HookStep step; }"
expect_edit 2 "infrastructure..' should depend on classes that reside in a package" \
  "edit: ArchUnit infrastructure rule" "$probe/infrastructure/HookStore.java"
reset_probe

java_file hookother.domain OtherRule 'public class OtherRule {}'
java_file hookcheck.domain HookRule "class HookRule { $base.hookother.domain.OtherRule other; }"
expect_edit 2 "should not depend on each other" "edit: ArchUnit domain isolation rule" \
  "$probe/domain/HookRule.java"
reset_probe

java_file hookcheck.domain HookRule 'public class HookRule {}'
java_file shared HookShared "class HookShared { $base.hookcheck.domain.HookRule rule; }"
expect_edit 2 "no classes that reside in any package ['$base'" "edit: ArchUnit shared rule" \
  "$main_dir/shared/HookShared.java"
reset_probe

mkdir -p "$test_dir"
printf '%s\n' "package $base;" \
  'class HookFailingTest {' \
  '    @org.junit.jupiter.api.Test' \
  '    void fails() { throw new AssertionError("hook probe failure"); }' \
  '}' > "$test_dir/HookFailingTest.java"
expect_stop 2 "hook probe failure" "stop: failing test"
rm "$test_dir/HookFailingTest.java"

history="$work/history"
git init -q -b main "$history"
git_history() {
  git -C "$history" -c user.name=test -c user.email=test@example.invalid -c commit.gpgsign=false "$@"
}
commit_history() {
  git_history add -A
  git_history commit -q -m "$1"
}

sample="src/test/java/sample"
mkdir -p "$history/scripts" "$history/docs" "$history/$sample/point/job" "$history/$sample/point/domain"
echo one > "$history/$sample/point/job/PointJobTest.java"
echo one > "$history/$sample/point/domain/PointTest.java"
echo one > "$history/scripts/old.sh"
echo one > "$history/README.md"
commit_history base
git_history switch -q -c change

expect_flags() {
  local reason=$1 label=$2
  local actual=0
  (cd "$history" && GITHUB_STEP_SUMMARY="$work/summary.md" "$tree/scripts/flag-guarded-changes.sh" main) \
    > "$work/output.log" 2>&1 || actual=$?
  report 0 "$actual" "$reason" "$label"
}

echo two > "$history/README.md"
echo two > "$history/$sample/point/domain/PointTest.java"
commit_history readme
expect_flags "No changes to checks" "flag: unguarded change has no warning"

git_history mv scripts/old.sh docs/old.sh
echo rules > "$history/AGENTS.md"
echo rules > "$history/$sample/ArchitectureTest.java"
echo rules > "$history/$sample/BatchApplicationTest.java"
echo rules > "$history/$sample/DomainCatalogTest.java"
mkdir -p "$history/$sample/shared/batch"
echo rules > "$history/$sample/shared/batch/JobRules.java"
git_history rm -q "$sample/point/job/PointJobTest.java"
commit_history guarded
expect_flags "::warning file=AGENTS.md::" "flag: agent rules"
expect_flags "::warning file=scripts/old.sh::" "flag: script moved out of scripts"
expect_flags "::warning file=$sample/ArchitectureTest.java::" "flag: architecture test"
expect_flags "::warning file=$sample/BatchApplicationTest.java::" "flag: exempt step list"
expect_flags "::warning file=$sample/DomainCatalogTest.java::" "flag: domain catalog test"
expect_flags "::warning file=$sample/shared/batch/JobRules.java::" "flag: job rules"
expect_flags "::warning file=$sample/point/job/PointJobTest.java::" "flag: deleted job test"
if grep -qF "file=README.md" "$work/output.log"; then
  echo "FAIL flag: README.md must not be flagged" >&2
  exit 1
fi
echo "ok   flag: README.md is not flagged"
