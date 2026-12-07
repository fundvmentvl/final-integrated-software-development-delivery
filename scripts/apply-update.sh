#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
patch --dry-run --batch -p1 < updates/queue-summary-v3.1.patch
patch --batch -p1 < updates/queue-summary-v3.1.patch
echo 'Source updated to 3.1.0 with queue summary. Run the SAME command: bash scripts/workflow.sh'
