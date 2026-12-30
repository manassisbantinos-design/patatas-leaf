#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk-25.0.5.1+2}"
export PATH="$JAVA_HOME/bin:$PATH"
ASM=asm-9.11.1.jar
[ -f "$ASM" ] || curl -sfL -o "$ASM" https://repo1.maven.org/maven2/org/ow2/asm/asm/9.11.1/asm-9.11.1.jar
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
