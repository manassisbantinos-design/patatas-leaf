#!/usr/bin/env bash
# Patatas Leaf AllTheLeaks soak test (terminal).
# Boots Leaf copy, samples RSS tree, slope MB/hour after warm-up.
# Leak suspect >5 MB/h (LeakGuardConfig.LEAK_MB_PER_HOUR), min 1h real.
# Usage: soak-alltheleaks.sh [--duration-min 1440] [--warmup-min 30]
#   [--sample-sec 60] [--heap dynamic|700M] [--server-dir DIR]
#   [--jar PATH] [--java PATH] [--out CSV] [--keep] [--dry-run]
# Short smoke: --duration-min 2 --warmup-min 0 --sample-sec 5 (verdict n/a <1h)
set -euo pipefail
SERVER_DIR="$HOME/workspace/patatas-leaf-test"; JAR=""; JAVA_BIN=""
HEAP="dynamic"; DURATION_MIN=1440; WARMUP_MIN=30; SAMPLE_SEC=60
OUT=""; KEEP=0; DRY_RUN=0; BOOT_TIMEOUT=300
while [ $# -gt 0 ]; do case "$1" in
 --server-dir) SERVER_DIR="$2"; shift 2;; --jar) JAR="$2"; shift 2;;
 --java) JAVA_BIN="$2"; shift 2;; --heap) HEAP="$2"; shift 2;;
 --duration-min) DURATION_MIN="$2"; shift 2;; --warmup-min) WARMUP_MIN="$2"; shift 2;;
 --sample-sec) SAMPLE_SEC="$2"; shift 2;; --out) OUT="$2"; shift 2;;
 --keep) KEEP=1; shift;; --dry-run) DRY_RUN=1; shift;;
 -h|--help) sed -n '2,9p' "$0"; exit 0;; *) echo "unknown $1" >&2; exit 2;; esac; done
[ -d "$SERVER_DIR/cache" ] || { echo "cache missing $SERVER_DIR" >&2; exit 2; }
[ -n "$JAR" ] || JAR="$(ls "$SERVER_DIR"/leaf-upstream/leaf-server/build/libs/leaf-paperclip-*.jar 2>/dev/null | head -1 || true)"
[ -f "$JAR" ] || { echo "jar not found" >&2; exit 2; }
[ -n "$JAVA_BIN" ] || JAVA_BIN="$(ls "$HOME"/workspace/tools/jdk-*/bin/java 2>/dev/null | head -1 || echo java)"
JAR_ABS="$(cd "$(dirname "$JAR")" && pwd)/$(basename "$JAR")"
[ -n "$OUT" ] || OUT="$HOME/workspace/patatas-leaf/soak-alltheleaks.csv"
# Dynamic heap cap (SECURITY-AUDIT #1, same rule as ferrite-ab.sh):
# never all of MemAvailable — reserve margin max(512MB, 25%) for JVM
# non-heap/OS/other agents. Capped heap <256MB = RAM-starved VM:
# refuse a real boot (exit 3) rather than OOM-kill neighbours over a
# long soak; dry-run only warns.
if [ "$HEAP" = dynamic ]; then
  AVAIL_MB=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
  MARGIN_MB=$((AVAIL_MB / 4)); [ "$MARGIN_MB" -lt 512 ] && MARGIN_MB=512
  HEAP_MB=$((AVAIL_MB - MARGIN_MB)); [ "$HEAP_MB" -lt 0 ] && HEAP_MB=0
  HEAP="${HEAP_MB}M"
  echo "dynamic heap: MemAvailable ${AVAIL_MB}MB - margin ${MARGIN_MB}MB = $HEAP"
  if [ "$HEAP_MB" -lt 256 ]; then
    if [ "$DRY_RUN" = 1 ]; then echo "WARNING: capped heap ${HEAP} < 256MB; a real run would abort (RAM-starved VM)" >&2
    else echo "ABORT: capped heap ${HEAP} < 256MB (MemAvailable ${AVAIL_MB}MB); retry when quiet" >&2; exit 3; fi
  fi
fi
if [ "$DRY_RUN" = 1 ]; then echo "DRY soak duration=${DURATION_MIN}m warmup=${WARMUP_MIN}m sample=${SAMPLE_SEC}s heap=$HEAP jar=$JAR_ABS out=$OUT threshold=5MB/h"; exit 0; fi
rss_tree_kb(){ ps -eo pid=,ppid=,rss= | awk -v root="$1" '{ppid[$1]=$2;rss[$1]=$3} END{t=0;q[1]=root;n=1;for(i=1;i<=n;i++){t+=rss[q[i]];for(p in ppid)if(ppid[p]==q[i])q[++n]=p}print t}'; }
work="$(mktemp -d /tmp/patatas-soak.XXXXXX)"; log="$work/boot.log"; fifo="$work/console.fifo"
cp -a "$SERVER_DIR/." "$work/"; echo eula=true > "$work/eula.txt"; mkfifo "$fifo"
mkdir -p "$(dirname "$OUT")"; [ -f "$OUT" ] || echo "timestamp,elapsed_min,rss_mb,heap,phase" > "$OUT"
( cd "$work" && exec "$JAVA_BIN" -Xms256M "-Xmx$HEAP" ${EXTRA_JAVA_FLAGS:-} -jar "$JAR_ABS" nogui <"$fifo" >"$log" 2>&1 ) & pid=$!; exec 3>"$fifo"
trap 'echo stop >&3 2>/dev/null||true; sleep 5; kill $pid 2>/dev/null||true' EXIT
waited=0; until grep -q 'Done (' "$log" 2>/dev/null; do kill -0 $pid 2>/dev/null || { tail -20 "$log"; exit 1; }; [ $waited -lt $BOOT_TIMEOUT ] || { echo boot timeout; exit 1; }; sleep 1; waited=$((waited+1)); done
grep -m1 'Done (' "$log"; start=$(date +%s); base=""; base_t=""; last=""; peak=0
total_sec=$((DURATION_MIN*60)); elapsed=0
while [ $elapsed -lt $total_sec ]; do
  rss=$(rss_tree_kb $pid); mb=$((rss/1024)); [ $mb -gt $peak ] && peak=$mb
  phase=warmup; [ $elapsed -ge $((WARMUP_MIN*60)) ] && phase=soak
  if [ "$phase" = soak ] && [ -z "$base" ]; then base=$mb; base_t=$elapsed; echo "baseline ${base}MB at ${elapsed}s"; fi
  last=$mb; echo "$(date -Is),$((elapsed/60)),$mb,$HEAP,$phase" >> "$OUT"
  echo "t=${elapsed}s rss=${mb}MB peak=${peak}MB $phase"
  kill -0 $pid 2>/dev/null || { echo "server died"; tail -20 "$log"; exit 1; }
  sleep "$SAMPLE_SEC"; elapsed=$(( $(date +%s) - start ))
done
echo tps >&3; sleep 3; grep -iE 'tps from last|current tps' "$log" | tail -1 || true
hours=$(awk -v e="$elapsed" -v b="${base_t:-0}" 'BEGIN{printf "%.3f",(e-b)/3600}')
slope=$(awk -v a="${base:-$last}" -v b="$last" -v h="$hours" 'BEGIN{if(h>0)printf "%.2f",(b-a)/h;else print "n/a"}')
verdict=$(awk -v h="$hours" -v s="$slope" 'BEGIN{if(h<1)print "INCONCLUSIVE (<1h, GC noise)";else if(s>5)print "LEAK SUSPECT";else print "OK no leak slope"}')
echo "RESULT duration=${DURATION_MIN}m baseline=${base:-n/a}MB last=${last}MB peak=${peak}MB slope=${slope}MB/h verdict=$verdict"
echo "CSV $OUT"
[ "$KEEP" = 1 ] && echo "kept $work" || rm -rf "$work"
trap - EXIT; echo stop >&3; sleep 5; kill $pid 2>/dev/null || true; exec 3>&-; wait $pid 2>/dev/null || true
