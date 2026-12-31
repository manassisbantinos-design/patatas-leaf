#!/usr/bin/env bash
# Integrate Patatas boosts into a Paper checkout (26.4.1 own fork,
# NOT Leaf). Usage: scripts/integrate-into-paper.sh <paper-checkout>
# Copies prototype packages + integration-paper config into
# paper-server/src/main/java/org/dreeam/leaf/ (package kept so the
# Ferrite NMS hook anchors match the Leaf build). Default off.
set -euo pipefail
PAPER="${1:?usage: integrate-into-paper.sh <paper-checkout-dir>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$PAPER/paper-server/src/main/java/org/dreeam/leaf"
[ -d "$PAPER/paper-server/src/main/java/io/papermc/paper" ] || {
  echo "not a Paper checkout (no paper-server io/papermc): $PAPER" >&2; exit 1; }
PACKAGES=(ferrite threadtweak noisium scalablelux krypton modernfix c2me lithium alltheleaks chunk)
for pkg in "${PACKAGES[@]}"; do
  from="$ROOT/prototype/src/main/java/org/dreeam/leaf/$pkg"
  [ -d "$from" ] || { echo "missing prototype package: $from" >&2; exit 1; }
  mkdir -p "$SRC/$pkg"; cp "$from"/*.java "$SRC/$pkg/"
done
mkdir -p "$SRC/patatas"
cp "$ROOT/integration-paper/org/dreeam/leaf/patatas/"*.java "$SRC/patatas/"
echo "integrated Patatas boosts into Paper: $SRC"
find "$SRC" -name '*.java' | sort
