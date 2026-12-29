#!/usr/bin/env bash
# Integrate Patatas Leaf prototype sources into a Leaf checkout so they
# compile into the paperclip jar. Idempotent. Usage:
#   scripts/integrate-into-leaf.sh <leaf-checkout-dir>
#
# Copies every boost module (all default off, config-gated):
#   prototype packages -> leaf-server .../org/dreeam/leaf/<pkg>/
#     ferrite (FastMap/FastMapHooks/FerriteConfig), threadtweak, noisium,
#     scalablelux, krypton, modernfix, c2me, lithium, alltheleaks,
#     chunk (governor/throttle/autosave/thermal policies +
#     ChunkPolicyCaller seam, no engine anchor yet)
#   integration/*.java -> .../leaf/config/modules/opt/
#     FerriteFastMap, ThreadTweak, Noisium, ScalableLux, KryptonNetwork,
#     ModernFixSubset, C2me, LithiumAudit, AllTheLeaksGuard, ChunkPolicies
#
# Does NOT apply the NMS StateHolder hook (patches/0001, context-regen
# required after applyPatches on JDK 25), and does not wire any boost
# into engine paths (Netty/worldgen/chunk/lighting) — config/policy
# prototypes only until each boost's A/B gate passes.
set -euo pipefail
LEAF="${1:?usage: integrate-into-leaf.sh <leaf-checkout-dir>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$LEAF/leaf-server/src/main/java/org/dreeam/leaf"
[ -d "$SRC/config/modules/opt" ] || { echo "not a Leaf checkout: $LEAF" >&2; exit 1; }

PACKAGES=(ferrite threadtweak noisium scalablelux krypton modernfix c2me lithium alltheleaks chunk)
MODULES=(FerriteFastMap ThreadTweak Noisium ScalableLux KryptonNetwork ModernFixSubset C2me LithiumAudit AllTheLeaksGuard ChunkPolicies)

for pkg in "${PACKAGES[@]}"; do
  from="$ROOT/prototype/src/main/java/org/dreeam/leaf/$pkg"
  [ -d "$from" ] || { echo "missing prototype package: $from" >&2; exit 1; }
  mkdir -p "$SRC/$pkg"
  cp "$from"/*.java "$SRC/$pkg/"
done

for mod in "${MODULES[@]}"; do
  [ -f "$ROOT/integration/$mod.java" ] || { echo "missing integration module: $mod.java" >&2; exit 1; }
  cp "$ROOT/integration/$mod.java" "$SRC/config/modules/opt/"
done

echo "integrated into $LEAF:"
for pkg in "${PACKAGES[@]}"; do
  find "$SRC/$pkg" -name '*.java' | sort
done
for mod in "${MODULES[@]}"; do
  echo "$SRC/config/modules/opt/$mod.java"
done
