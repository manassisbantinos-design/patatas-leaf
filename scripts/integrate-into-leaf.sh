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
#   Config API split (CI #69): Leaf 26.2+ rewrote config
#   (ConfigModule interface + @ConfigClassInfo/@ConfigInfo, no
#   ConfigModules/EnumConfigCategory), so 26.2/26.3 compile failed
#   with 78 cannot-find-symbol errors. integration-new/ holds the
#   same 10 modules on the new API; which set is copied is decided
#   by the checkout itself (config/ConfigModule.java vs
#   config/ConfigModules.java), never by a version guess. Neither
#   marker = unknown API = fail loud, copy nothing.
#
# Does NOT apply the NMS StateHolder hook (patches/0001, context-regen
# required after applyPatches on JDK 25), and does not wire any boost
# into engine paths (Netty/worldgen/chunk/lighting) — config/policy
# prototypes only until each boost's A/B gate passes.
set -euo pipefail
LEAF="${1:?usage: integrate-into-leaf.sh <leaf-checkout-dir>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC=""
for cand in \
  "$LEAF/leaf-server/src/main/java/org/dreeam/leaf" \
  "$LEAF/Leaf-Server/src/main/java/org/dreeam/leaf" \
  "$LEAF/leaf-server/src/minecraft/java/org/dreeam/leaf"; do
  if [ -d "$cand/config/modules/opt" ]; then SRC="$cand"; break; fi
done
[ -n "$SRC" ] || { echo "not a Leaf checkout (no config/modules/opt): $LEAF" >&2; exit 1; }
echo "Leaf source root: $SRC"

PACKAGES=(ferrite threadtweak noisium scalablelux krypton modernfix c2me lithium alltheleaks chunk)
MODULES=(FerriteFastMap ThreadTweak Noisium ScalableLux KryptonNetwork ModernFixSubset C2me LithiumAudit AllTheLeaksGuard ChunkPolicies)

for pkg in "${PACKAGES[@]}"; do
  from="$ROOT/prototype/src/main/java/org/dreeam/leaf/$pkg"
  [ -d "$from" ] || { echo "missing prototype package: $from" >&2; exit 1; }
  mkdir -p "$SRC/$pkg"
  cp "$from"/*.java "$SRC/$pkg/"
done

if [ -f "$SRC/config/ConfigModule.java" ] && [ ! -f "$SRC/config/ConfigModules.java" ]; then
  INTEGRATION="integration-new"
elif [ -f "$SRC/config/ConfigModules.java" ]; then
  INTEGRATION="integration"
else
  echo "unknown Leaf config API (no config/ConfigModule.java nor ConfigModules.java under $SRC): refusing to guess" >&2
  exit 1
fi
echo "config API: $INTEGRATION"
for mod in "${MODULES[@]}"; do
  [ -f "$ROOT/$INTEGRATION/$mod.java" ] || { echo "missing integration module: $INTEGRATION/$mod.java" >&2; exit 1; }
  cp "$ROOT/$INTEGRATION/$mod.java" "$SRC/config/modules/opt/"
done

echo "integrated into $LEAF:"
for pkg in "${PACKAGES[@]}"; do
  find "$SRC/$pkg" -name '*.java' | sort
done
for mod in "${MODULES[@]}"; do
  echo "$SRC/config/modules/opt/$mod.java"
done
