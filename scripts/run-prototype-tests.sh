#!/usr/bin/env bash
# Patatas Leaf usable gate: compile every prototype source and run
# every prototype *Test main, not a hand-picked subset.
#
# KryptonFlushHandler(+Test) are the only exclusion: they need Netty,
# which exists in the leaf-build job / paperclip libraries but not in
# the fast unit-test job. Everything else must compile and pass here,
# so a new boost test can never silently sit unrun in CI.
#
# Usage: scripts/run-prototype-tests.sh
# Env:   JAVA_HOME (optional; java/javac taken from it when set)
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if [ -n "${JAVA_HOME:-}" ]; then
  JAVAC="$JAVA_HOME/bin/javac"
  JAVA="$JAVA_HOME/bin/java"
else
  JAVAC="javac"
  JAVA="java"
fi
command -v "$JAVAC" >/dev/null || { echo "FAIL: javac not found ($JAVAC)" >&2; exit 1; }
command -v "$JAVA" >/dev/null || { echo "FAIL: java not found ($JAVA)" >&2; exit 1; }

OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT

mapfile -t SOURCES < <(find prototype/src -name '*.java' ! -name 'KryptonFlushHandler*.java' | sort)
[ "${#SOURCES[@]}" -gt 0 ] || { echo "FAIL: no prototype sources" >&2; exit 1; }

echo "compiling ${#SOURCES[@]} prototype sources (excl. KryptonFlushHandler*: needs Netty)"
"$JAVAC" -d "$OUT" "${SOURCES[@]}" || { echo "FAIL: prototype compile" >&2; exit 1; }

mapfile -t TEST_FILES < <(find prototype/src/test -name '*Test.java' ! -name 'KryptonFlushHandler*.java' | sort)
[ "${#TEST_FILES[@]}" -gt 0 ] || { echo "FAIL: no prototype tests discovered" >&2; exit 1; }

pass=0
fail=0
failed=()
for f in "${TEST_FILES[@]}"; do
  # prototype/src/test/java/org/dreeam/leaf/<pkg>/<Name>Test.java
  #   -> org.dreeam.leaf.<pkg>.<Name>Test
  rel="${f#prototype/src/test/java/}"
  cls="${rel%.java}"
  cls="${cls//\//.}"
  echo "== $cls"
  if "$JAVA" -cp "$OUT" "$cls"; then
    pass=$((pass + 1))
  else
    fail=$((fail + 1))
    failed+=("$cls")
  fi
done

echo "prototype tests: $pass passed, $fail failed, ${#TEST_FILES[@]} total (KryptonFlushHandlerTest excluded: Netty)"
if [ "$fail" -ne 0 ]; then
  printf 'FAILED: %s\n' "${failed[@]}" >&2
  exit 1
fi
