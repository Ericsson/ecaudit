#!/usr/bin/env bash
#
# Copyright 2026 Telefonaktiebolaget LM Ericsson
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

#
# run-ci.sh - Run the jobs from .github/workflows/test.yml locally.
#
# Each suite maps to a job in the workflow. Jobs that are run for a Java matrix
# (11 and 17) in the workflow are run once per Java version here.
#
# Usage:
#   ./bin/run-ci.sh                   # run all suites on all Java versions
#   ./bin/run-ci.sh --list            # list available suites
#   ./bin/run-ci.sh unit              # run one or more suites by key
#   ./bin/run-ci.sh --java 17 unit it # restrict the matrix suites to one Java version
#   ./bin/run-ci.sh --keep-going      # (default) continue after a failed suite and show a summary
#   ./bin/run-ci.sh --fail-fast       # stop at the first failed suite
#
# Suite keys:
#   code-analysis   Code analysis (matrix: Java 11, 17)
#   unit            Unit tests (matrix: Java 11, 17)
#   unit-target17   Java 17 target 17 unit test (always Java 17)
#   it              Integration tests (matrix: Java 11, 17)
#   it-target17     Java 17 target 17 integration tests (always Java 17)
#
# JDKs are located through JAVA_HOME_<ver>_X64 (the GitHub runner convention),
# /usr/lib/jvm/java-<ver>-openjdk-*, or ~/.sdkman/candidates/java/<ver>*.
# The codecov upload step and the codeql workflow are not run locally.
#
# Every suite is run with "clean" first. Each CI job starts from a fresh checkout, and without clean the jar plugin
# reuses an already shaded jar, so the shade plugin shades it again and warns about hundreds of overlapping classes.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
cd "$REPO_ROOT"

# key -> "Name|matrix(yes/no)|fixed java|maven goals+args"
ALL_KEYS=(code-analysis unit unit-target17 it it-target17)
declare -A SUITE_NAME SUITE_MATRIX SUITE_JAVA SUITE_ARGS

add_suite() { SUITE_NAME["$1"]="$2"; SUITE_MATRIX["$1"]="$3"; SUITE_JAVA["$1"]="$4"; SUITE_ARGS["$1"]="$5"; }

add_suite code-analysis "Code analysis"                        yes ""   "install pmd:check pmd:cpd-check license:check javadoc:jar -DskipTests=true -DskipITs=true"
add_suite unit          "Unit tests"                           yes ""   "test jacoco:report"
add_suite unit-target17 "Java 17 target 17 unit test"          no  17   "test jacoco:report -Dmaven.compiler.target=17 -Dmaven.compiler.source=17"
add_suite it            "Integration tests"                    yes ""   "test-compile failsafe:integration-test failsafe:verify"
add_suite it-target17   "Java 17 target 17 integration tests" no  17   "test-compile failsafe:integration-test failsafe:verify -Dmaven.compiler.target=17 -Dmaven.compiler.source=17"

MATRIX_JAVA=(11 17)
ONLY_JAVA=""
FAIL_FAST=0
SELECTED=()

list_suites() {
    echo "Available suites:"
    for k in "${ALL_KEYS[@]}"; do
        printf "  %-16s %s\n" "$k" "${SUITE_NAME[$k]}"
    done
    exit 0
}

usage() {
    sed -n '/^# run-ci.sh - /,/^set -euo/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'
    exit 0
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        -h|--help)    usage ;;
        --list)       list_suites ;;
        --java)       [[ $# -ge 2 ]] || { echo "--java needs a version" >&2; exit 2; }
                      [[ "$2" =~ ^[0-9]+$ ]] || { echo "Invalid Java version: $2" >&2; exit 2; }
                      ONLY_JAVA="$2"; shift 2 ;;
        --fail-fast)  FAIL_FAST=1; shift ;;
        --keep-going) FAIL_FAST=0; shift ;;
        all)          SELECTED=("${ALL_KEYS[@]}"); shift ;;
        -*)           echo "Unknown option: $1" >&2; exit 2 ;;
        *)            [[ -n "${SUITE_NAME[$1]:-}" ]] || { echo "Unknown suite: $1 (use --list)" >&2; exit 2; }
                      SELECTED+=("$1"); shift ;;
    esac
done

[[ ${#SELECTED[@]} -gt 0 ]] || SELECTED=("${ALL_KEYS[@]}")

# Print the JAVA_HOME of the requested major version, or nothing if not found.
find_jdk() {
    local ver="$1" var="JAVA_HOME_${1}_X64" cand
    if [[ -n "${!var:-}" && -x "${!var}/bin/java" ]]; then echo "${!var}"; return; fi
    for cand in /usr/lib/jvm/java-"$ver"-openjdk-* /usr/lib/jvm/temurin-"$ver"* /usr/lib/jvm/adoptium-"$ver"* \
                "$HOME"/.sdkman/candidates/java/"$ver".*; do
        if [[ -x "$cand/bin/java" ]]; then echo "$cand"; return; fi
    done
}

declare -a RESULTS
overall_rc=0
ARTIFACT_DIR="$REPO_ROOT/ci-artifacts/$(date +%Y%m%d-%H%M%S)"

run_job() {
    local key="$1" java="$2"
    local label="${SUITE_NAME[$key]} [$key, Java $java]"
    local jdk
    jdk="$(find_jdk "$java")"
    if [[ -z "$jdk" ]]; then
        echo "ERROR: no JDK $java found (set JAVA_HOME_${java}_X64)" >&2
        RESULTS+=("FAIL  $label  (JDK $java not found)")
        overall_rc=1
        return
    fi

    mkdir -p "$ARTIFACT_DIR"
    local logfile="$ARTIFACT_DIR/$key-java$java.log"
    echo ""
    echo "==================================================================="
    echo "==> $label"
    echo "==> JAVA_HOME=$jdk"
    echo "==> \$ mvn --batch-mode --activate-profiles github clean ${SUITE_ARGS[$key]}"
    echo "==> console log: $logfile"
    echo "==================================================================="

    # shellcheck disable=SC2086  # args are intentionally word-split into maven args
    set +e
    JAVA_HOME="$jdk" PATH="$jdk/bin:$PATH" \
        mvn --batch-mode --activate-profiles github clean ${SUITE_ARGS[$key]} 2>&1 | tee "$logfile"
    local rc=${PIPESTATUS[0]}
    set -e

    if [[ $rc -eq 0 ]]; then
        RESULTS+=("PASS  $label")
    else
        RESULTS+=("FAIL  $label  (log: $logfile)")
        overall_rc=1
    fi
}

for key in "${SELECTED[@]}"; do
    if [[ "${SUITE_MATRIX[$key]}" == "yes" ]]; then
        versions=("${MATRIX_JAVA[@]}")
        [[ -z "$ONLY_JAVA" ]] || versions=("$ONLY_JAVA")
    else
        # Fixed-Java suites are skipped if --java asks for a different version.
        if [[ -n "$ONLY_JAVA" && "$ONLY_JAVA" != "${SUITE_JAVA[$key]}" ]]; then
            RESULTS+=("SKIP  ${SUITE_NAME[$key]} [$key] (needs Java ${SUITE_JAVA[$key]})")
            continue
        fi
        versions=("${SUITE_JAVA[$key]}")
    fi
    for v in "${versions[@]}"; do
        run_job "$key" "$v"
        if [[ $FAIL_FAST -eq 1 && $overall_rc -ne 0 ]]; then break 2; fi
    done
done

echo ""
echo "==================================================================="
echo "Summary"
echo "==================================================================="
for r in "${RESULTS[@]}"; do echo "  $r"; done
echo ""
if [[ $overall_rc -eq 0 ]]; then
    echo "All selected steps passed."
else
    echo "One or more steps failed."
fi
exit $overall_rc
