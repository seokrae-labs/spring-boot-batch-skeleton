#!/usr/bin/env bash
set -euo pipefail

base_ref=${1:?usage: flag-guarded-changes.sh <base-ref>}

guarded='^(scripts/|\.claude/|\.github/workflows/|AGENTS\.md$|CLAUDE\.md$|build\.gradle$|settings\.gradle$|\.gitattributes$|src/test/java/(.*/)?(ArchitectureTest|BatchApplicationTest|DomainCatalogTest|JobRules|JobRulesTest|StepTransactionRules|StepTransactionRulesTest)\.java$|src/test/java/(.*/)?job/)'

merge_base=$(git merge-base "$base_ref" HEAD)
changed=$(git -c core.quotePath=false diff --name-only --no-renames "$merge_base" HEAD | grep -E "$guarded" || true)

if [ -z "$changed" ]; then
  echo "No changes to checks, build rules, or agent rules."
  exit 0
fi

summary=${GITHUB_STEP_SUMMARY:-/dev/stdout}
{
  echo "### Changes to checks, build rules, or agent rules"
  echo
  echo "These files decide what the build and the coding agents are allowed to do. Review them by hand before merging."
  echo
  while IFS= read -r file; do
    echo "- \`$file\`"
  done <<< "$changed"
} >> "$summary"

while IFS= read -r file; do
  echo "::warning file=$file::This file defines checks, build rules, or agent rules. Review the change by hand."
done <<< "$changed"
