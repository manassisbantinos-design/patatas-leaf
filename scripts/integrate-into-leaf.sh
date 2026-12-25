#!/usr/bin/env bash
# Integrate Patatas Leaf prototype sources into a Leaf checkout so they
# compile into the paperclip jar. Idempotent. Usage:
#   scripts/integrate-into-leaf.sh <leaf-checkout-dir>
# Copies: FastMap/FerriteConfig -> leaf-server .../leaf/ferrite/
#         integration/FerriteFastMap.java -> config/modules/opt/
#         ThreadTweak/Noisium config prototypes -> .../leaf/<pkg>/
# Does NOT apply the NMS StateHolder hook (patches/0001, context-regen
# required after applyPatches on JDK 25). Flag default off.
set -euo pipefail
LEAF="${1:?usage: integrate-into-leaf.sh <leaf-checkout-dir>}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$LEAF/leaf-server/src/main/java/org/dreeam/leaf"
[ -d "$SRC/config/modules/opt" ] || { echo "not a Leaf checkout: $LEAF" >&2; exit 1; }
mkdir -p "$SRC/ferrite" "$SRC/threadtweak" "$SRC/noisium" "$SRC/scalablelux" "$SRC/krypton" "$SRC/modernfix" "$SRC/c2me" "$SRC/lithium" "$SRC/alltheleaks"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/ferrite/"*.java "$SRC/ferrite/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/threadtweak/"*.java "$SRC/threadtweak/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/noisium/"*.java "$SRC/noisium/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/krypton/"*.java "$SRC/krypton/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/modernfix/"*.java "$SRC/modernfix/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/scalablelux/"*.java "$SRC/scalablelux/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/c2me/"*.java "$SRC/c2me/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/lithium/"*.java "$SRC/lithium/"
cp "$ROOT/integration/FerriteFastMap.java" "$ROOT/integration/ScalableLux.java" "$ROOT/integration/Noisium.java" "$ROOT/integration/ThreadTweak.java" "$SRC/config/modules/opt/"
cp "$ROOT/integration/KryptonNetwork.java" "$SRC/config/modules/opt/"
cp "$ROOT/integration/ModernFixSubset.java" "$SRC/config/modules/opt/"
cp "$ROOT/integration/C2me.java" "$SRC/config/modules/opt/"
cp "$ROOT/integration/LithiumAudit.java" "$SRC/config/modules/opt/"
cp "$ROOT/prototype/src/main/java/org/dreeam/leaf/alltheleaks/"*.java "$SRC/alltheleaks/"
cp "$ROOT/integration/AllTheLeaksGuard.java" "$SRC/config/modules/opt/"
echo "integrated into $LEAF:"
find "$SRC/ferrite" "$SRC/threadtweak" "$SRC/noisium" "$SRC/scalablelux" "$SRC/krypton" "$SRC/modernfix" "$SRC/c2me" "$SRC/lithium" "$SRC/alltheleaks" -name '*.java' | sort
echo "$SRC/config/modules/opt/FerriteFastMap.java"
echo "$SRC/config/modules/opt/KryptonNetwork.java"
echo "$SRC/config/modules/opt/ModernFixSubset.java"
