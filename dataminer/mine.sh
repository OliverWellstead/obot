#!/usr/bin/env bash
# Run dataminer from any folder.
#
#   ./mine.sh mine samples/pvp-guide.vtt -n Notch
set -euo pipefail
cd "$(dirname "$0")/.."
exec python3 -m dataminer "$@"
