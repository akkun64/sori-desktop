#!/usr/bin/env bash
# Copy sori-plus's YouTube Music / WARP / JSON code into shared/.
# Usage: scripts/sync-shared.sh [path to sori-plus]   (default ../sori-plus)
set -euo pipefail
cd "$(dirname "$0")/.."
src=${1:-../sori-plus}/java/com/sori/plus
[ -d "$src/yt" ] && [ -d "$src/net" ] || { echo "no $src/{yt,net}" >&2; exit 1; }
for d in yt net; do
  rm -rf "shared/com/sori/plus/$d"
  mkdir -p shared/com/sori/plus
  cp -r "$src/$d" "shared/com/sori/plus/$d"
done
git status --short shared 2>/dev/null || true
echo "Copied $src/{yt,net} into shared/"
