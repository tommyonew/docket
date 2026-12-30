#!/bin/bash
# Proves that the proof can fail. Each patch in tools/sabotage takes away one protection. It is applied to a copy of the
# last commit, never to this folder, and then the proof or a golden test must turn red with the expected sign.
set -euo pipefail
cd "$(dirname "$0")/.."
patches="$PWD/tools/sabotage"
copy="$(mktemp -d)"
trap 'rm -rf -- "${copy:?}"' EXIT
git archive HEAD | tar -x -C "$copy"
cd "$copy"

DOCKER_HOST="${DOCKER_HOST:-$(docker context inspect --format '{{.Endpoints.docker.Host}}')}"
export DOCKER_HOST TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
results=docket-service/build/test-results

# Three seeds, because the third round has the stop of three days.
proof() { ./gradlew --quiet :docket-service:proof -Pproof.seeds=3 >"$copy/run.log" 2>&1; }
golden() { ./gradlew --quiet :docket-service:test --tests '*.GoldenTariffTest' >"$copy/run.log" 2>&1; }

stop() {
    echo "$1" >&2
    tail -n 20 "$copy/run.log" >&2
    exit 1
}

# Without a patch everything is green. Otherwise a red run would say nothing about the patch.
proof || stop "The proof is red without any patch."
golden || stop "The golden tests are red without any patch."
echo "without a patch: green"

# check <patch> <run> <folder with its results> <expected sign>
check() {
    patch --quiet -p1 <"$patches/$1.patch" >"$copy/run.log" || stop "$1 does not fit the code any more."
    # Without the results of the run before. They would stand in for a run that ends before its first test.
    rm -rf -- "${copy:?}/$results"
    if "$2"; then stop "$1: still green, so nothing notices it."; fi
    grep -qsE "$4" "$results/$3"/*.xml || stop "$1: red, but without the sign $4."
    echo "$1: red, $(grep -ohE "$4" "$results/$3"/*.xml | sort -u | sed -n 1p)"
    patch --quiet -R -p1 <"$patches/$1.patch"
}

a2='A2: the books have [^,"]+'
check X1-new-lrn-for-each-try proof proof "$a2"
check X2-never-ask-never-stop proof proof "$a2"
check X3-send-order-after-the-commit proof proof 'A[13]: DK[^,<"]+'
check X4-early-notice-thrown-away proof proof 'A3: DK[^<"]+: (true|false)'
check X5-unknown-measure-ignored golden test 'AssertionFailedError: Done'
