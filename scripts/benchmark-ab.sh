#!/usr/bin/env bash
# Patatas Leaf A/B benchmark: Ferrite FastMap flag off vs on.
#
# STATUS: written without a built Patatas Leaf jar (no JDK 25 in the
# dev VM). Boot/RSS capture is generic and should work against any
# Paper/Leaf paperclip jar; heap (jcmd) and TPS (console command)
# capture are best-effort placeholders marked TODO-VERIFY — check them
# against the first real jar before quoting any number. See
# BENCHMARK.md for the full matrix and pass criteria.
#
# Usage:
#   scripts/benchmark-ab.sh --jar leaf.jar --world ./world-copy \
#       [--runs 3] [--java java] [--heap 1G] [--idle-seconds 300] \
#       [--config-file leaf.yml] [--out results.csv] [--dry-run]
#
# Each run: copies the world to a temp dir (original untouched), sets
# performance.ferrite-fastmap in the config copy, boots the server,
# waits for the "Done (" line, idles, samples RSS, tries heap/TPS
# capture, then stops the server via console "stop".
set -euo pipefail

JAR=""
WORLD=""
RUNS=3
JAVA_BIN="java"
HEAP="1G"
IDLE_SECONDS=300
BOOT_TIMEOUT=600
CONFIG_FILE=""          # relative to server dir; auto-detect if empty
OUT="benchmark-results.csv"
DRY_RUN=0

while [ $# -gt 0 ]; do
    case "$1" in
        --jar) JAR="$2"; shift 2 ;;
        --world) WORLD="$2"; shift 2 ;;
        --runs) RUNS="$2"; shift 2 ;;
        --java) JAVA_BIN="$2"; shift 2 ;;
        --heap) HEAP="$2"; shift 2 ;;
        --idle-seconds) IDLE_SECONDS="$2"; shift 2 ;;
        --boot-timeout) BOOT_TIMEOUT="$2"; shift 2 ;;
        --config-file) CONFIG_FILE="$2"; shift 2 ;;
        --out) OUT="$2"; shift 2 ;;
        --dry-run) DRY_RUN=1; shift ;;
        -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
        *) echo "unknown arg: $1" >&2; exit 2 ;;
    esac
done

if [ "$DRY_RUN" -eq 1 ]; then
    echo "DRY RUN — plan only, nothing booted:"
    echo "  jar=${JAR:-<required>} world=${WORLD:-<required>} runs=$RUNS"
    echo "  java=$JAVA_BIN heap=$HEAP idle=${IDLE_SECONDS}s boot_timeout=${BOOT_TIMEOUT}s"
    echo "  matrix: ferrite-fastmap=false x$RUNS, then =true x$RUNS (same world copy each)"
    echo "  metrics per run: boot_seconds, idle_rss_kb, heap_used (jcmd, TODO-VERIFY),"
    echo "                   tps (console 'tps', TODO-VERIFY), boot log kept per run"
    echo "  output CSV: $OUT"
    exit 0
fi

[ -n "$JAR" ] || { echo "--jar is required" >&2; exit 2; }
[ -n "$WORLD" ] || { echo "--world is required" >&2; exit 2; }
[ -f "$JAR" ] || { echo "jar not found: $JAR" >&2; exit 2; }
[ -d "$WORLD" ] || { echo "world dir not found: $WORLD" >&2; exit 2; }
command -v "$JAVA_BIN" >/dev/null || { echo "java not found: $JAVA_BIN" >&2; exit 2; }

JAR_ABS="$(cd "$(dirname "$JAR")" && pwd)/$(basename "$JAR")"
echo "flag,run,boot_seconds,idle_rss_kb,heap_used,tps,log" > "$OUT"

# Set performance.ferrite-fastmap in a YAML config copy. Handles the
# nested form:
#   performance:
#     ferrite-fastmap: false
# and a flat "ferrite-fastmap: false" line. If the key is absent the
# flag patch is probably not in the jar yet — fail loud, do not fake it.
set_flag() {
    local config="$1" value="$2"
    if grep -qE '^[[:space:]]*ferrite-fastmap:' "$config"; then
        # portable in-place edit (no GNU/BSD sed -i differences)
        awk -v v="$value" '
            /^[[:space:]]*ferrite-fastmap:/ {
                sub(/:.*/, ": " v); print; next
            }
            { print }
        ' "$config" > "$config.tmp" && mv "$config.tmp" "$config"
    else
        echo "ERROR: ferrite-fastmap key not found in $config" >&2
        echo "Flag patch not in this jar, or wrong --config-file." >&2
        return 1
    fi
    grep -E '^[[:space:]]*ferrite-fastmap:' "$config"
}

run_once() {
    local flag="$1" run="$2"
    local work log fifo pid start end boot_seconds rss_kb heap_used tps
    work="$(mktemp -d "${TMPDIR:-/tmp}/patatas-leaf-bench.XXXXXX")"
    log="$work/server.log"
    fifo="$work/console.fifo"
    echo "== flag=$flag run=$run work=$work"

    cp -a "$WORLD" "$work/world"
    # First boot generates configs; to set the flag before the measured
    # boot we need the config file present. TODO-VERIFY: exact Leaf
    # config filename/key layout once the patch exists. Until then the
    # caller pre-seeds $WORLD/../<config> or passes --config-file
    # pointing at a template copied next to the world copy.
    local config_rel="${CONFIG_FILE:-leaf.yml}"
    if [ -f "$(dirname "$WORLD")/$config_rel" ]; then
        cp "$(dirname "$WORLD")/$config_rel" "$work/$config_rel"
    elif [ -f "$config_rel" ]; then
        cp "$config_rel" "$work/$config_rel"
    else
        echo "ERROR: config template $config_rel not found next to world or in cwd." >&2
        echo "Boot the jar once by hand, copy its config there, re-run." >&2
        return 1
    fi
    set_flag "$work/$config_rel" "$flag"
    echo "eula=true" > "$work/eula.txt"

    mkfifo "$fifo"
    start="$(date +%s)"
    ( cd "$work" && exec "$JAVA_BIN" "-Xms$HEAP" "-Xmx$HEAP" \
        -jar "$JAR_ABS" nogui < "$fifo" > "$log" 2>&1 ) &
    pid=$!
    exec 3>"$fifo"   # hold console open

    # Wait for Done, server death, or timeout.
    boot_seconds=""
    local waited=0
    while [ "$waited" -lt "$BOOT_TIMEOUT" ]; do
        if grep -q 'Done (' "$log" 2>/dev/null; then
            end="$(date +%s)"; boot_seconds=$((end - start)); break
        fi
        kill -0 "$pid" 2>/dev/null || break
        sleep 2; waited=$((waited + 2))
    done
    if [ -z "$boot_seconds" ]; then
        echo "ERROR: server did not reach Done (flag=$flag run=$run); see $log" >&2
        echo "$flag,$run,BOOT_FAILED,,,,\"$log\"" >> "$OUT"
        kill "$pid" 2>/dev/null || true
        exec 3>&-
        return 1
    fi
    grep -m1 'Ferrite FastMap' "$log" || \
        echo "WARN: no '[PatatasLeaf] Ferrite FastMap' boot line in $log (patch missing?)"
    echo "boot: ${boot_seconds}s; idling ${IDLE_SECONDS}s"
    sleep "$IDLE_SECONDS"

    # Idle RSS of the JVM process (KB, Linux /proc; ps fallback).
    if [ -r "/proc/$pid/status" ]; then
        rss_kb="$(awk '/^VmRSS:/ {print $2}' "/proc/$pid/status")"
    else
        rss_kb="$(ps -o rss= -p "$pid" | tr -d ' ')"
    fi

    # TODO-VERIFY heap: jcmd needs the same JDK/user; output format
    # varies. Recorded raw; parse by hand for the first real runs.
    heap_used="n/a"
    if command -v jcmd >/dev/null 2>&1; then
        heap_used="$(jcmd "$pid" GC.heap_info 2>/dev/null | head -1 || echo n/a)"
    fi

    # TODO-VERIFY TPS: Leaf/Paper console 'tps' output format; capture
    # the log tail after sending it and extract by hand until verified.
    echo "tps" >&3
    sleep 5
    tps="$(grep -iE 'tps from last|current tps' "$log" | tail -1 || echo n/a)"

    echo "stop" >&3
    local stop_waited=0
    while kill -0 "$pid" 2>/dev/null && [ "$stop_waited" -lt 120 ]; do
        sleep 2; stop_waited=$((stop_waited + 2))
    done
    kill -0 "$pid" 2>/dev/null && kill "$pid" || true
    exec 3>&-
    wait "$pid" 2>/dev/null || true

    echo "$flag,$run,$boot_seconds,${rss_kb:-n/a},\"$heap_used\",\"$tps\",\"$log\"" >> "$OUT"
    echo "done: flag=$flag run=$run boot=${boot_seconds}s rss=${rss_kb:-n/a}KB log=$log"
    echo "     (world copy + log kept in $work for inspection; delete manually)"
}

for flag in false true; do
    for run in $(seq 1 "$RUNS"); do
        run_once "$flag" "$run"
    done
done

echo
echo "Results: $OUT"
cat "$OUT"
echo
echo "Compare medians per flag (BENCHMARK.md pass criteria: idle RSS"
echo "lower by >=20MB with flag on, TPS >= baseline-0.2, boot not slower)."
echo "Heap/TPS columns are TODO-VERIFY placeholders until checked on a"
echo "real Patatas Leaf jar — do not quote them as measurements yet."
