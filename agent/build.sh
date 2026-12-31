#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk-25.0.5.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
ASM=asm-9.11.1.jar
# CI #78: silent curl -sf failed exit 22 with no log line. Be loud,
# retry, and fall back to older ASM on Maven Central (API used here
# is stable across 9.7+). Never proceed with a partial/HTML file.
if [ ! -s "$ASM" ]; then
  ok=0
  for v in 9.11.1 9.9.1 9.8 9.7.1; do
    echo "fetching ASM $v from Maven Central"
    if curl -fSL --retry 3 --retry-delay 2 -o "$ASM.tmp" \
        "https://repo1.maven.org/maven2/org/ow2/asm/asm/$v/asm-$v.jar"; then
      mv "$ASM.tmp" "$ASM"; ok=1; echo "ASM $v OK ($(stat -c%s "$ASM") bytes)"; break
    fi
    echo "ASM $v fetch failed (curl exit $?), trying next" >&2
  done
  [ "$ok" = 1 ] || { echo "ERROR: could not download ASM from Maven Central" >&2; exit 1; }
fi
rm -rf build/classes && mkdir -p build/classes
javac -cp "$ASM" -d build/classes \
  ../prototype/src/main/java/org/dreeam/leaf/ferrite/FastMap.java \
  ../prototype/src/main/java/org/dreeam/leaf/ferrite/FastMapHooks.java \
  ../prototype/src/main/java/org/dreeam/leaf/ferrite/FerriteConfig.java \
  src/main/java/org/dreeam/leaf/agent/PatatasAgent.java
cd build/classes && jar xf ../../$ASM && rm -rf META-INF && cd ../..
printf 'Manifest-Version: 1.0\nPremain-Class: org.dreeam.leaf.agent.PatatasAgent\nCan-Redefine-Classes: false\nCan-Retransform-Classes: false\n' > build/MANIFEST.MF
jar cfm patatas-agent.jar build/MANIFEST.MF -C build/classes .
ls -l patatas-agent.jar; sha256sum patatas-agent.jar
