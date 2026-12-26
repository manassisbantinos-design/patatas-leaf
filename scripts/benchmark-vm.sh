#!/usr/bin/env bash
# Patatas Leaf VM boot/RSS benchmark (terminal, no browser).
#
# Why VM-specific: in this VM Java direct HTTPS is blocked (SSLException
# on paperclip's mojang download), so a fresh temp dir never boots.
# This script copies an already-booted server dir (cache/ + libraries/
# + versions/ + world/ present, e.g. ~/workspace/patatas-leaf-test)
# to a temp dir per run, boots it there with a phone-like heap
# (default dynamic = MemAvailable minus margin, see below; pass
# --heap 700M for the Kirin 710 test), samples RSS of the whole process
# tree every second, and records boot time, peak RSS and idle RSS.
# Original server dir is never modified.
#
# Usage:
#   scripts/benchmark-vm.sh [--server-dir DIR] [--jar PATH]
#       [--java PATH] [--heap 700M] [--runs 1] [--idle-seconds 30]
#       [--boot-timeout 300] [--out results.csv] [--keep] [--dry-run]
#
# Defaults match this VM: server-dir ~/workspace/patatas-leaf-test,
# jar <server-dir>/leaf-upstream/leaf-server/build/libs/
# leaf-paperclip-*.jar, java ~/workspace/tools/jdk-*/bin/java.
# Extra JVM flags: EXTRA_JAVA_FLAGS="-Dpatatas.ferrite-fastmap=true"
# RAM guard: an explicit --heap also needs MemAvailable >= heap +
# 512MiB margin (real run aborts exit 3, dry-run warns), same margin
# rule as benchmark-ab.sh; dynamic heap reserves it by construction.
set -euo pipefail

SERVER_DIR="$HOME/workspace/patatas-leaf-test"
JAR=""
JAVA_BIN=""
HEAP="dynamic"
RUNS=1
IDLE_SECONDS=30
BOOT_TIMEOUT=300
OUT=""
KEEP=0
DRY_RUN=0

while [ $# -gt 0 ]; do
    case "$1" in
        --server-dir|--jar|--java|--heap|--runs|--idle-seconds|\
        --boot-timeout|--out)
            [ $# -ge 2 ] || { echo "ERROR: $1 needs a value" >&2; exit 2; } ;;
    esac
    case "$1" in
        --server-dir) SERVER_DIR="$2"; shift 2 ;;
        --jar) JAR="$2"; shift 2 ;;
        --java) JAVA_BIN="$2"; shift 2 ;;
        --heap) HEAP="$2"; shift 2 ;;
        --runs) RUNS="$2"; shift 2 ;;
        --idle-seconds) IDLE_SECONDS="$2"; shift 2 ;;
        --boot-timeout) BOOT_TIMEOUT="$2"; shift 2 ;;
        --out) OUT="$2"; shift 2 ;;
        --keep) KEEP=1; shift ;;
        --dry-run) DRY_RUN=1; shift ;;
        -h|--help) sed -n '2,24p' "$0"; exit 0 ;;
        *) echo "unknown arg: $1" >&2; exit 2 ;;
    esac
done

# Validate numeric args up front (exit 2), as benchmark-ab.sh does:
# unvalidated, --runs 0/abc made seq produce no runs and the script
# exited 0 with a header-only CSV (fake success, verified); --idle-
# seconds abc failed only after a real boot; --boot-timeout 0/abc
# skipped the Done wait and killed a healthy server as BOOT_FAILED.
validate_int_range() {  # name value min max; echoes normalized value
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

# Echo heap size in kB, or return 1 if unparseable (JVM syntax:
# integer + optional g/G, m/M, k/K suffix; no suffix means bytes).
# An explicit heap was previously passed unchecked to -Xmx: --heap
# abc died inside the JVM after the server-dir copy, and --heap 100G
# had no RAM guard at all (only dynamic reserved a margin).
parse_heap_kb() {
    local raw="$1" num suffix
    [[ "$raw" =~ ^([0-9]+)([gGmMkK]?)$ ]] || return 1
    num="${BASH_REMATCH[1]}"; suffix="${BASH_REMATCH[2]}"
    [ "${#num}" -le 12 ] || return 1  # kB product cannot overflow 64-bit
    num=$((10#$num))   # 10# : leading zeros are not octal here
    [ "$num" -gt 0 ] || return 1
    case "$suffix" in
        g|G) echo $((num * 1024 * 1024)) ;;
        m|M) echo $((num * 1024)) ;;
        k|K) echo "$num" ;;
        "")  echo $(((num + 1023) / 1024)) ;;  # bytes, ceil to kB
    esac
}
EXPLICIT_HEAP=0; HEAP_KB=""
if [ "$HEAP" != dynamic ]; then
    EXPLICIT_HEAP=1
    HEAP_KB="$(parse_heap_kb "$HEAP")" || {
        echo "ERROR: invalid --heap '$HEAP' (want dynamic, 700M, 1G, or plain bytes)" >&2
        exit 2; }
    # run_once boots with -Xms256M, so a smaller -Xmx cannot start.
    [ "$HEAP_KB" -ge $((256 * 1024)) ] || {
        echo "ERROR: --heap '$HEAP' < 256M (boot uses -Xms256M)" >&2; exit 2; }
fi

[ -d "$SERVER_DIR" ] || { echo "server dir not found: $SERVER_DIR" >&2; exit 2; }
[ -d "$SERVER_DIR/cache" ] || {
    echo "ERROR: $SERVER_DIR/cache missing — paperclip would try to" >&2
    echo "download mojang jar over Java HTTPS (blocked in this VM)." >&2
    echo "Boot once with cache pre-seeded via curl, then re-run." >&2
    exit 2
}
if [ -z "$JAR" ]; then
    JAR="$(ls "$SERVER_DIR"/leaf-upstream/leaf-server/build/libs/leaf-paperclip-*.jar 2>/dev/null | head -1 || true)"
fi
[ -n "$JAR" ] && [ -f "$JAR" ] || { echo "paperclip jar not found (pass --jar)" >&2; exit 2; }
if [ -z "$JAVA_BIN" ]; then
    JAVA_BIN="$(ls "$HOME"/workspace/tools/jdk-*/bin/java 2>/dev/null | head -1 || true)"
    [ -n "$JAVA_BIN" ] || JAVA_BIN="java"
fi
command -v "$JAVA_BIN" >/dev/null 2>&1 || [ -x "$JAVA_BIN" ] || {
    echo "java not found: $JAVA_BIN" >&2; exit 2; }
JAR_ABS="$(cd "$(dirname "$JAR")" && pwd)/$(basename "$JAR")"
[ -n "$OUT" ] || OUT="$HOME/workspace/patatas-leaf/benchmark-vm-results.csv"

# Resolve dynamic ONCE, before dry-run AND real runs (previously only
# dry-run resolved it, so a real default run passed -Xmxdynamic).
# Never hand the JVM all of MemAvailable (SECURITY-AUDIT #1, same rule
# as ferrite-ab.sh): metaspace/direct buffers/thread stacks + OS +
# other agents live outside -Xmx, so reserve margin =
# max(512MB, 25% of MemAvailable) and cap heap at the rest. A capped
# heap under 256MB means the VM is RAM-starved: refuse a real boot
# (exit 3) instead of OOM-killing neighbours; dry-run only warns.
if [ "$HEAP" = dynamic ]; then
    AVAIL_MB=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
    MARGIN_MB=$((AVAIL_MB / 4))
    [ "$MARGIN_MB" -lt 512 ] && MARGIN_MB=512
    HEAP_MB=$((AVAIL_MB - MARGIN_MB))
    [ "$HEAP_MB" -lt 0 ] && HEAP_MB=0
    HEAP="${HEAP_MB}M"
    echo "dynamic heap: MemAvailable ${AVAIL_MB}MB - margin ${MARGIN_MB}MB = $HEAP"
    if [ "$HEAP_MB" -lt 256 ]; then
        if [ "$DRY_RUN" -eq 1 ]; then
            echo "WARNING: capped heap ${HEAP} < 256MB; a real run would abort (RAM-starved VM)" >&2
        else
            echo "ABORT: capped heap ${HEAP} < 256MB (MemAvailable ${AVAIL_MB}MB); retry when quiet" >&2
            exit 3
        fi
    fi
fi

# Explicit heap: same heap+512MiB margin rule as benchmark-ab.sh.
# Dynamic heap already reserved max(512MB, 25%) above. Dry-run only
# warns (plan inspection on a starved VM stays possible); a real run
# aborts exit 3 before copying/booting anything.
if [ "$EXPLICIT_HEAP" -eq 1 ]; then
    AVAIL_KB=$(awk '/^MemAvailable:/{print $2}' /proc/meminfo)
    REQUIRED_KB=$((HEAP_KB + 512 * 1024))
    if [ -z "$AVAIL_KB" ] || [ "$AVAIL_KB" -lt "$REQUIRED_KB" ]; then
        if [ "$DRY_RUN" -eq 1 ]; then
            echo "WARNING: MemAvailable ${AVAIL_KB:-unknown}kB < required ${REQUIRED_KB}kB (heap $HEAP + 512MiB margin); a real run would abort" >&2
        else
            echo "ABORT: MemAvailable ${AVAIL_KB:-unknown}kB < required ${REQUIRED_KB}kB (heap $HEAP + 512MiB margin); retry when quiet" >&2
            exit 3
        fi
    else
        echo "RAM guard OK: MemAvailable $((AVAIL_KB / 1024))MiB >= required $((REQUIRED_KB / 1024))MiB (heap $HEAP + 512MiB margin)"
    fi
fi

if [ "$DRY_RUN" -eq 1 ]; then
    echo "DRY RUN — plan only, nothing booted:"
    echo "  server_dir=$SERVER_DIR jar=$JAR_ABS"
    echo "  java=$JAVA_BIN heap=$HEAP runs=$RUNS idle=${IDLE_SECONDS}s"
    echo "  extra_flags=${EXTRA_JAVA_FLAGS:-<none>}"
    echo "  metrics: boot_seconds (start->Done), peak_rss_kb (1s tree"
    echo "           sampling), idle_rss_kb (last sample after idle), tps line"
    echo "  output CSV: $OUT"
    exit 0
fi

# Sum RSS (KB) of pid + all descendants. Paperclip may fork the real
# server JVM, so sampling only the launcher pid undercounts badly.
rss_tree_kb() {
    ps -eo pid=,ppid=,rss= | awk -v root="$1" '
        { ppid[$1]=$2; rss[$1]=$3 }
        END {
            total=0; queue[1]=root; n=1
            for (i=1; i<=n; i++) {
                total += rss[queue[i]]
                for (p in ppid) if (ppid[p]==queue[i]) queue[++n]=p
            }
            print total
        }'
}

now_ms() { date +%s%3N; }

mkdir -p "$(dirname "$OUT")"
[ -f "$OUT" ] || echo "timestamp,run,heap,extra_flags,boot_seconds,peak_rss_kb,idle_rss_kb,tps,log" > "$OUT"

run_once() {
    local run="$1" work log fifo pid start_ms done_ms boot_s
    local peak=0 idle_rss="" waited=0 tps=""
    work="$(mktemp -d "${TMPDIR:-/tmp}/patatas-leaf-vm-bench.XXXXXX")"
    log="$work/boot.log"; fifo="$work/console.fifo"
    echo "== run=$run work=$work heap=$HEAP flags=${EXTRA_JAVA_FLAGS:-none}"
    cp -a "$SERVER_DIR/." "$work/"
    rm -f "$work/boot.log" "$work/boot2.log"
    echo "eula=true" > "$work/eula.txt"
    mkfifo "$fifo"

    start_ms="$(now_ms)"
    # shellcheck disable=SC2086
    ( cd "$work" && exec "$JAVA_BIN" -Xms256M "-Xmx$HEAP" \
        ${EXTRA_JAVA_FLAGS:-} -jar "$JAR_ABS" nogui \
        < "$fifo" > "$log" 2>&1 ) &
    pid=$!
    exec 3>"$fifo"

    boot_s=""
    while [ "$waited" -lt "$BOOT_TIMEOUT" ]; do
        local r; r="$(rss_tree_kb "$pid")"
        [ "$r" -gt "$peak" ] && peak="$r"
        if grep -q 'Done (' "$log" 2>/dev/null; then
            done_ms="$(now_ms)"
            boot_s="$(awk -v a="$start_ms" -v b="$done_ms" 'BEGIN{printf "%.1f",(b-a)/1000}')"
            break
        fi
        kill -0 "$pid" 2>/dev/null || break
        sleep 1; waited=$((waited+1))
    done

    if [ -z "$boot_s" ]; then
        echo "ERROR: no Done within ${BOOT_TIMEOUT}s (run=$run); tail:" >&2
        tail -20 "$log" >&2 || true
        echo "$(date -Is),$run,$HEAP,\"${EXTRA_JAVA_FLAGS:-}\",BOOT_FAILED,$peak,,,\"$log\"" >> "$OUT"
        kill "$pid" 2>/dev/null || true
        exec 3>&-; wait "$pid" 2>/dev/null || true
        [ "$KEEP" -eq 1 ] || rm -rf "$work"
        return 1
    fi
    grep -m1 'Done (' "$log" || true
    echo "boot=${boot_s}s peak_rss_so_far=${peak}KB; idling ${IDLE_SECONDS}s"

    local i r
    for i in $(seq 1 "$IDLE_SECONDS"); do
        r="$(rss_tree_kb "$pid")"
        [ "$r" -gt "$peak" ] && peak="$r"
        idle_rss="$r"
        sleep 1
    done

    echo "tps" >&3; sleep 3
    tps="$(grep -iE 'tps from last|current tps' "$log" | tail -1 | tr ',' ';' || true)"

    echo "stop" >&3
    local stop_waited=0
    while kill -0 "$pid" 2>/dev/null && [ "$stop_waited" -lt 90 ]; do
        sleep 2; stop_waited=$((stop_waited+2))
    done
    kill -0 "$pid" 2>/dev/null && kill "$pid" || true
    exec 3>&-; wait "$pid" 2>/dev/null || true

    echo "$(date -Is),$run,$HEAP,\"${EXTRA_JAVA_FLAGS:-}\",$boot_s,$peak,${idle_rss:-},\"$tps\",\"$log\"" >> "$OUT"
    echo "RESULT run=$run boot=${boot_s}s peak_rss=$((peak/1024))MB idle_rss=$(( ${idle_rss:-0} / 1024 ))MB tps=${tps:-n/a}"
    [ "$KEEP" -eq 1 ] && echo "kept: $work" || rm -rf "$work"
}

for run in $(seq 1 "$RUNS"); do
    run_once "$run"
done
echo "CSV: $OUT"
tail -n "$RUNS" "$OUT"
