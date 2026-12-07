#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
DOCKER=${DOCKER:-docker}
command -v "$DOCKER" >/dev/null 2>&1 || DOCKER=/Applications/Docker.app/Contents/Resources/bin/docker
"$DOCKER" run --rm -v "$PWD/scripts:/tools:ro" -v "$PWD/evidence/performance:/results:ro" maven:3.9-eclipse-temurin-21   java /tools/ComparePerformance.java /results
