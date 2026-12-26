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
#
# RAM GUARD: aborts loud (exit 3) before any boot — and before a
# --dry-run plan is printed — when MemAvailable (/proc/meminfo) is
# below heap + 512MiB margin for JVM native memory/OS/other procs.
# Re-checked before every run. --heap accepts JVM sizes like 512M,
# 1G, 1048576K or plain bytes; anything else fails loud (exit 2).
# BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE=<kB> overrides the MemAvailable
# reading for guard testing only; a WARN is printed when it is used.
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
        -h|--help) sed -n '2,27p' "$0"; exit 0 ;;
        *) echo "unknown arg: $1" >&2; exit 2 ;;
    esac
done

# Validate numeric args up front (exit 2): unvalidated, --runs 0/-1/abc
# made seq produce no runs and the script exited 0 with a header-only
# CSV (fake success, no data); --idle-seconds abc failed only after a
# real boot (sleep error); --boot-timeout 0/abc skipped the Done wait
# and killed a healthy server as BOOT_FAILED. Echoes the normalized
# value (10# : leading zeros are not octal); digit cap avoids overflow.
validate_int_range() {  # name value min max
    local name="$1" value="$2" min="$3" max="$4"
    if ! [[ "$value" =~ ^[0-9]+$ ]] || [ "${#value}" -gt 6 ] \
        || [ "$((10#$value))" -lt "$min" ] || [ "$((10#$value))" -gt "$max" ]; then
        echo "ERROR: $name must be an integer in [$min, $max], got '$value'" >&2
        return 1
    fi
    echo "$((10#$value))"
}
RUNS="$(validate_int_range --runs "$RUNS" 1 100)" || exit 2
IDLE_SECONDS="$(validate_int_range --idle-seconds "$IDLE_SECONDS" 0 86400)" || exit 2
BOOT_TIMEOUT="$(validate_int_range --boot-timeout "$BOOT_TIMEOUT" 1 86400)" || exit 2

# --- RAM guard -------------------------------------------------------
# The dev VM has had ~486MB MemAvailable while the default heap is 1G:
# booting there swaps/OOMs and every number is garbage. Refuse up
# front instead. Margin covers metaspace/code cache/thread stacks/
# direct buffers plus the OS and whatever else is running.
RAM_MARGIN_KB=$((512 * 1024))

# Echo heap size in kB, or return 1 if unparseable. JVM syntax:
# integer + optional g/G, m/M, k/K suffix; no suffix means bytes.
parse_heap_kb() {
    local raw="$1" num suffix
    [[ "$raw" =~ ^([0-9]+)([gGmMkK]?)$ ]] || return 1
    num="${BASH_REMATCH[1]}"; suffix="${BASH_REMATCH[2]}"
    # Cap digits so the kB multiplication cannot overflow 64-bit.
    [ "${#num}" -le 12 ] || return 1
    num=$((10#$num))   # 10# : leading zeros are not octal here
    [ "$num" -gt 0 ] || return 1
    case "$suffix" in
        g|G) echo $((num * 1024 * 1024)) ;;
        m|M) echo $((num * 1024)) ;;
        k|K) echo "$num" ;;
        "")  echo $(((num + 1023) / 1024)) ;;  # bytes, ceil to kB
    esac
}

# Echo MemAvailable in kB, or return 1 if it cannot be determined.
mem_available_kb() {
    if [ -n "${BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE:-}" ]; then
        if ! [[ "$BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE" =~ ^[0-9]+$ ]] \
            || [ "${#BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE}" -gt 12 ]; then
            # >12 digits would overflow 64-bit bash arithmetic and can
            # wrap to a huge positive, silently bypassing the guard.
            echo "ERROR: BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE must be integer kB (<=12 digits), got '$BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE'" >&2
            return 1
        fi
        echo "WARN: BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE in use (guard testing only)" >&2
        echo "$((10#$BENCHMARK_MEM_AVAILABLE_KB_OVERRIDE))"
        return 0
    fi
    [ -r /proc/meminfo ] || return 1
    awk '/^MemAvailable:/ { print $2; found=1 } END { exit !found }' \
        /proc/meminfo
}

check_ram_guard() {
    local heap_kb avail_kb required_kb
    if ! heap_kb="$(parse_heap_kb "$HEAP")"; then
        echo "ERROR: unparseable --heap '$HEAP' (want e.g. 512M, 1G, 1048576K, or plain bytes)" >&2
        exit 2
    fi
    if ! avail_kb="$(mem_available_kb)" || [ -z "$avail_kb" ]; then
        echo "ERROR: cannot determine MemAvailable (/proc/meminfo) — refusing to boot blind." >&2
        exit 3
    fi
    required_kb=$((heap_kb + RAM_MARGIN_KB))
    if [ "$avail_kb" -lt "$required_kb" ]; then
        echo "ERROR: RAM guard — NOT booting." >&2
        echo "  MemAvailable: $((avail_kb / 1024))MiB" >&2
        echo "  required:     $((required_kb / 1024))MiB (heap $HEAP = $((heap_kb / 1024))MiB + 512MiB margin)" >&2
        echo "  Free RAM, use a smaller --heap, or run on a bigger machine." >&2
        echo "  (Benchmarking under swap/OOM pressure produces garbage numbers.)" >&2
        exit 3
    fi
    echo "RAM guard OK: MemAvailable $((avail_kb / 1024))MiB >= required $((required_kb / 1024))MiB (heap $HEAP + 512MiB margin)"
}

check_ram_guard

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

# Echo one CSV field, always quoted, internal quotes doubled (RFC 4180).
# heap_used/tps are raw jcmd/console lines and $log derives from
# TMPDIR: any of them can contain '"' or ',' — unescaped, that shifts
# every later column and silently corrupts the row for compare.py.
csv_field() {
    local v="$1"
    v="${v//\"/\"\"}"
    printf '"%s"' "$v"
}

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

# SIGTERM, 10s grace, then SIGKILL; always reap. Without escalation a
# server ignoring SIGTERM hangs `wait` forever (stop path) or keeps
# holding RAM into the next run (BOOT_FAILED path).
terminate_pid() {
    local pid="$1" waited=0
    kill -0 "$pid" 2>/dev/null || return 0
    kill "$pid" 2>/dev/null || true
    while kill -0 "$pid" 2>/dev/null && [ "$waited" -lt 10 ]; do
        sleep 2; waited=$((waited + 2))
    done
    if kill -0 "$pid" 2>/dev/null; then
        echo "WARN: pid $pid ignored SIGTERM for 10s — SIGKILL" >&2
        kill -9 "$pid" 2>/dev/null || true
    fi
    wait "$pid" 2>/dev/null || true
}

run_once() {
    local flag="$1" run="$2"
    # Memory may have dropped since startup / the previous run.
    # NOTE: check_ram_guard exit()s the whole script on failure —
    # deliberate: low RAM invalidates the rest of the matrix too.
    check_ram_guard
    local work log fifo pid start end boot_seconds rss_kb heap_used tps
    work="$(mktemp -d "${TMPDIR:-/tmp}/patatas-leaf-bench.XXXXXX")" || return 1
    log="$work/server.log"
    fifo="$work/console.fifo"
    echo "== flag=$flag run=$run work=$work"

    # Explicit || return 1 below: run_once is called with || in the
    # matrix loop, which disables set -e inside the function body.
    cp -a "$WORLD" "$work/world" || return 1
    # First boot generates configs; to set the flag before the measured
    # boot we need the config file present. TODO-VERIFY: exact Leaf
    # config filename/key layout once the patch exists. Until then the
    # caller pre-seeds $WORLD/../<config> or passes --config-file
    # pointing at a template copied next to the world copy.
    local config_rel="${CONFIG_FILE:-leaf.yml}"
    if [ -f "$(dirname "$WORLD")/$config_rel" ]; then
        cp "$(dirname "$WORLD")/$config_rel" "$work/$config_rel" || return 1
    elif [ -f "$config_rel" ]; then
        cp "$config_rel" "$work/$config_rel" || return 1
    else
        echo "ERROR: config template $config_rel not found next to world or in cwd." >&2
        echo "Boot the jar once by hand, copy its config there, re-run." >&2
        return 1
    fi
    # Must not boot with the flag unset — that would fake the A/B.
    set_flag "$work/$config_rel" "$flag" || return 1
    echo "eula=true" > "$work/eula.txt" || return 1

    mkfifo "$fifo" || return 1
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
        printf '%s,%s,BOOT_FAILED,,,,%s\n' "$flag" "$run" "$(csv_field "$log")" >> "$OUT"
        exec 3>&-
        terminate_pid "$pid"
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

    echo "stop" >&3 || true
    local stop_waited=0
    while kill -0 "$pid" 2>/dev/null && [ "$stop_waited" -lt 120 ]; do
        sleep 2; stop_waited=$((stop_waited + 2))
    done
    exec 3>&-
    # No-op if already exited; SIGTERM->SIGKILL if stop was ignored.
    terminate_pid "$pid"

    printf '%s,%s,%s,%s,%s,%s,%s\n' "$flag" "$run" "$boot_seconds" \
        "${rss_kb:-n/a}" "$(csv_field "$heap_used")" \
        "$(csv_field "$tps")" "$(csv_field "$log")" >> "$OUT"
    echo "done: flag=$flag run=$run boot=${boot_seconds}s rss=${rss_kb:-n/a}KB log=$log"
    echo "     (world copy + log kept in $work for inspection; delete manually)"
}

# One failed run (BOOT_FAILED, missing config, ...) must not abort the
# whole matrix under set -e: record it, continue, report the count.
# RAM-guard failure still aborts everything (exit inside run_once).
failed_runs=0
for flag in false true; do
    for run in $(seq 1 "$RUNS"); do
        run_once "$flag" "$run" || {
            failed_runs=$((failed_runs + 1))
            echo "WARN: flag=$flag run=$run failed — continuing matrix" >&2
        }
    done
done

echo
[ "$failed_runs" -eq 0 ] || echo "WARN: $failed_runs run(s) failed (see BOOT_FAILED rows / errors above)"
echo "Results: $OUT"
cat "$OUT"
echo
echo "Compare medians per flag (BENCHMARK.md pass criteria: idle RSS"
echo "lower by >=20MB with flag on, TPS >= baseline-0.2, boot not slower)."
echo "Heap/TPS columns are TODO-VERIFY placeholders until checked on a"
echo "real Patatas Leaf jar — do not quote them as measurements yet."
# Matrix completed, but any failed run keeps the overall exit nonzero.
[ "$failed_runs" -eq 0 ] || exit 1
