#!/usr/bin/env bash
# Captures baseline only. A later improved run must use the same harness and limits.
set -euo pipefail
cd "$(dirname "$0")/.."
DOCKER=${DOCKER:-docker}
command -v "$DOCKER" >/dev/null 2>&1 || DOCKER=/Applications/Docker.app/Contents/Resources/bin/docker
OUT="$PWD/evidence/performance"
mkdir -p "$OUT"
[[ ! -e "$OUT/baseline-summary.csv" ]] || { echo 'Baseline results already exist; preserve them before a deliberate rerun.' >&2; exit 1; }
"$DOCKER" inspect cen4025-final-perf >/dev/null 2>&1 && { echo 'Benchmark container already exists; inspect it before restarting.' >&2; exit 1; }
"$DOCKER" run --rm -v "$PWD/scripts:/tools:ro" -v "$OUT:/results" maven:3.9-eclipse-temurin-21 java /tools/PerformanceFixture.java /results/fixture.json
"$DOCKER" run -d --name cen4025-final-perf --label cen4025.project=final-performance --cpus=1 --memory=512m --env-file .env   -e RESERVATION_SLOT_COUNT=1000 -e RESERVATION_STATE_FILE=/fixtures/fixture.json   -v "$OUT/fixture.json:/fixtures/fixture.json:ro" cen4025-final:performance-baseline
trap '"$DOCKER" rm -f cen4025-final-perf >/dev/null 2>&1 || true' EXIT
# The private fixture is read-only; this workload sends only public reads.
ready=0
for attempt in $(seq 1 30); do
  if "$DOCKER" exec cen4025-final-perf bash -c 'echo > /dev/tcp/127.0.0.1/8080' 2>/dev/null; then ready=1;break;fi
  sleep 1
done
[[ "$ready" == 1 ]] || { "$DOCKER" logs cen4025-final-perf;exit 1; }
"$DOCKER" inspect cen4025-final-perf --format 'image={{.Image}} cpus={{.HostConfig.NanoCpus}} memory_bytes={{.HostConfig.Memory}}' > "$OUT/baseline-environment.txt"
"$DOCKER" info --format 'engine={{.ServerVersion}} architecture={{.Architecture}} os={{.OSType}} cpus={{.NCPU}} memory_bytes={{.MemTotal}}' >> "$OUT/baseline-environment.txt"
date -u +%FT%TZ >> "$OUT/baseline-environment.txt"
"$DOCKER" run --rm --network container:cen4025-final-perf -v "$PWD/scripts:/tools:ro" -v "$OUT:/results" maven:3.9-eclipse-temurin-21   java /tools/AvailabilityBenchmark.java http://127.0.0.1:8080 baseline /results
"$DOCKER" logs cen4025-final-perf > "$OUT/baseline-runtime.log" 2>&1
