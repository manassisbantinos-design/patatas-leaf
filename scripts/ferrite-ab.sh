#!/usr/bin/env bash
# Ferrite FastMap A/B (VM): interleaved off/on, config+flag engage verified.
# Previous A/B was invalid: -D alone does NOT engage; needs
# config/leaf-global.yml performance.ferrite-fastmap.enabled=true too.
# CI19 jar has NO NMS FastMap hook (all its A/B = off-vs-off, no RAM claim);
# default jar is CI29 (first with ferrite NMS applied, default OFF).
# ON run is valid ONLY with exact log 'Ferrite FastMap engaged'; OFF only
# with 'Ferrite FastMap off' and no 'engaged' anywhere. Invalid runs are
# excluded from medians and make the script exit 4.
# Usage: ferrite-ab.sh [--runs 3] [--heap 700M|dynamic] [--idle-seconds 30]
#        [--server-dir DIR] [--jar PATH] [--out CSV] [--dry-run]
# Gate: idle RSS median on <= off-20MB, boot median <= off+5%, TPS 20.
# Medians/gate use ONLY this invocation's rows; $OUT is append-only history
# and must never contaminate the verdict with rows from earlier runs.
# RAM guard: real runs abort if MemAvailable <1500MB (dry-run exempt).
# --heap dynamic: MemAvailable minus margin max(512MB, 25%) for JVM
# non-heap/OS/other agents; guard re-checks heap+margin at boot time.
# Work dirs go on disk under bench-tmp/, NOT /tmp (tmpfs = RAM-backed).
set -euo pipefail
RUNS=3; HEAP=700M; IDLE=30; DRY=0; MIN_AVAIL_MB=1500
SERVER_DIR="$HOME/workspace/patatas-leaf-test"
JAR="$HOME/workspace/patatas-leaf-ci29/leaf-upstream/leaf-server/build/libs/leaf-paperclip-26.1.2.local-SNAPSHOT.jar"
OUT="$HOME/workspace/goals/patatas-leaf-java-fork/hidden_files/benchmark-ferrite-ab-ci29.csv"
TMP_PARENT="$HOME/workspace/goals/patatas-leaf-java-fork/hidden_files/bench-tmp"
JAVA_BIN="$(ls "$HOME"/workspace/tools/jdk-*/bin/java 2>/dev/null | head -1)"
while [ $# -gt 0 ]; do case "$1" in
  --runs) RUNS="$2"; shift 2;; --heap) HEAP="$2"; shift 2;;
  --idle-seconds) IDLE="$2"; shift 2;; --server-dir) SERVER_DIR="$2"; shift 2;;
  --jar) JAR="$2"; shift 2;; --out) OUT="$2"; shift 2;;
  --dry-run) DRY=1; shift;; *) echo "unknown: $1" >&2; exit 2;; esac; done
# Resolve dynamic ONCE so off/on share identical heap (A/B validity).
# Never hand JVM all of MemAvailable: metaspace/direct buffers/thread
# stacks/code cache + OS + other agents live outside -Xmx, so reserve
# margin = max(512MB, 25% of MemAvailable) and cap heap at the rest.
DYNAMIC_MARGIN_MB=0
if [ "$HEAP" = dynamic ]; then
  DYN_AVAIL_MB=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
  DYNAMIC_MARGIN_MB=$((DYN_AVAIL_MB / 4))
  [ "$DYNAMIC_MARGIN_MB" -lt 512 ] && DYNAMIC_MARGIN_MB=512
  DYN_HEAP_MB=$((DYN_AVAIL_MB - DYNAMIC_MARGIN_MB))
  [ "$DYN_HEAP_MB" -lt 0 ] && DYN_HEAP_MB=0
  HEAP="${DYN_HEAP_MB}M"
  echo "dynamic heap: MemAvailable ${DYN_AVAIL_MB}MB - margin ${DYNAMIC_MARGIN_MB}MB = $HEAP"
fi
# HEAP_MB=${HEAP%M} below feeds the RAM guard; a non-<n>M heap (e.g. 4G)
# made that test error out and silently left NEED_MB at the 1500MB floor.
[[ "$HEAP" =~ ^[0-9]+M$ ]] || { echo "heap must be <n>M or dynamic: $HEAP" >&2; exit 2; }
# Jar/server checks first: a missing jar must fail loud even on a
# RAM-starved VM, never be masked by the RAM guard below.
[ -d "$SERVER_DIR/cache" ] || { echo "no cache in $SERVER_DIR" >&2; exit 2; }
[ -f "$JAR" ] || { echo "jar missing: $JAR" >&2; exit 2; }
echo "plan: runs/cond=$RUNS heap=$HEAP idle=${IDLE}s jar=$JAR out=$OUT tmp=$TMP_PARENT"
AVAIL=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
if [ "$DRY" = 1 ]; then
  echo "dry-run: no boot; RAM guard exempt (MemAvailable ${AVAIL}MB, real run needs >=${MIN_AVAIL_MB}MB)"
  exit 0
fi
[ -n "$JAVA_BIN" ] && [ -x "$JAVA_BIN" ] || { echo "java missing: '$JAVA_BIN'" >&2; exit 2; }
INVALID_RUNS=0
# Refuse to boot into a RAM-starved VM (other agents): numbers would lie
# and RSS would swap/OOM. Floor is 1500MB even for a 700M heap.
HEAP_MB=${HEAP%M}
# Dynamic: require heap+margin still available NOW (MemAvailable may
# have dropped since resolve); explicit heap: margin is 0, unchanged.
NEED_MB=$MIN_AVAIL_MB
HEAP_NEED_MB=$((HEAP_MB + DYNAMIC_MARGIN_MB))
[ "$HEAP_NEED_MB" -gt "$NEED_MB" ] && NEED_MB=$HEAP_NEED_MB
if [ "$AVAIL" -lt "$NEED_MB" ]; then
  echo "ABORT: MemAvailable ${AVAIL}MB < ${NEED_MB}MB (min ${MIN_AVAIL_MB}MB, heap ${HEAP_MB}MB, margin ${DYNAMIC_MARGIN_MB}MB); retry when quiet" >&2; exit 3; fi
mkdir -p "$(dirname "$OUT")" "$TMP_PARENT"
CSV_HEADER="timestamp,order,condition,heap,boot_s,peak_rss_kb,idle_rss_kb,engage_log,tps"
[ -f "$OUT" ] || echo "$CSV_HEADER" > "$OUT"
# Current-run-only CSV for medians/gate (see header note); rows are dual-
# appended to $OUT (history) and here, and only this file is analysed.
CURRENT_CSV="$(mktemp "$TMP_PARENT/ferrite-ab-current.XXXXXX")"
echo "$CSV_HEADER" > "$CURRENT_CSV"
trap 'rm -f "$CURRENT_CSV"' EXIT
rss_tree() { ps -eo pid=,ppid=,rss= | awk -v r="$1" '{p[$1]=$2;s[$1]=$3}END{t=0;q[1]=r;n=1;for(i=1;i<=n;i++){t+=s[q[i]];for(x in p)if(p[x]==q[i])q[++n]=x}print t}'; }
set_ferrite() { # $1=work $2=true|false ; scoped to ferrite-fastmap block only
  python3 - "$1/config/leaf-global.yml" "$2" <<'PY'
import re,sys
p,val=sys.argv[1],sys.argv[2]; s=open(p).read()
s2,n=re.subn(r'(ferrite-fastmap:\s*\n\s*enabled:\s*)(true|false)',r'\g<1>'+val,s,count=1)
assert n==1, "ferrite-fastmap.enabled not found"
open(p,'w').write(s2)
PY
}
run_once() { # $1=order $2=off|on
  local work log fifo pid start boot="" peak=0 idle_rss=0 waited=0 flags="" row
  mkdir -p "$TMP_PARENT"
  work="$(mktemp -d "$TMP_PARENT/ferrite-ab.XXXXXX")"; log="$work/boot.log"; fifo="$work/fifo"
  cp -a "$SERVER_DIR/." "$work/"; echo "eula=true" > "$work/eula.txt"; mkfifo "$fifo"
  if [ "$2" = on ]; then set_ferrite "$work" true; flags="-Dpatatas.ferrite-fastmap=true";
  else set_ferrite "$work" false; fi
  start=$(date +%s%3N)
  (cd "$work" && exec "$JAVA_BIN" -Xms256M "-Xmx$HEAP" $flags -jar "$JAR" nogui <"$fifo" >"$log" 2>&1) &
  pid=$!; exec 3>"$fifo"
  while [ "$waited" -lt 300 ]; do
    r=$(rss_tree "$pid"); [ "$r" -gt "$peak" ] && peak=$r
    grep -q 'Done (' "$log" 2>/dev/null && { boot=$(awk -v a="$start" -v b="$(date +%s%3N)" 'BEGIN{printf "%.1f",(b-a)/1000}'); break; }
    kill -0 "$pid" 2>/dev/null || break; sleep 1; waited=$((waited+1)); done
  engage=$(grep -m1 'Ferrite FastMap engaged' "$log" | sed 's/.*] //' || true)
  [ -n "$engage" ] || engage=$(grep -m1 'Ferrite FastMap' "$log" | sed 's/.*] //' || true)
  # Engage proof is mandatory; "on" alone is only a flag log, not construction.
  # ON: exact 'Ferrite FastMap engaged' required. OFF: 'Ferrite FastMap off'
  # required AND no 'Ferrite FastMap engaged' anywhere in the log.
  valid=1
  if [ "$2" = on ]; then
    grep -q 'Ferrite FastMap engaged' "$log" || valid=0
  else
    grep -q 'Ferrite FastMap off' "$log" || valid=0
    if grep -q 'Ferrite FastMap engaged' "$log"; then valid=0; fi
  fi
  if [ "$valid" = 0 ]; then
    INVALID_RUNS=$((INVALID_RUNS+1)); engage="INVALID:$engage"
    echo "INVALID run $1 $2 engage='$engage' (excluded from medians)" >&2
  fi
  samples=""
  for i in $(seq 1 "$IDLE"); do r=$(rss_tree "$pid"); [ "$r" -gt "$peak" ] && peak=$r
    [ "$i" -gt $((IDLE-10)) ] && samples="$samples $r"; sleep 1; done
  idle_rss=$(echo $samples | tr ' ' '\n' | sort -n | awk '{a[NR]=$1}END{print a[int((NR+1)/2)]}')
  # Subshell writes: if the server already died, the fifo has no reader
  # and a bare builtin echo >&3 kills THIS script with SIGPIPE (verified:
  # rc=-13, '|| true' does not save it); the subshell absorbs it instead,
  # so the dead run still gets its CSV row and later runs still happen.
  (echo tps >&3) 2>/dev/null || true; sleep 3
  tps=$(grep -iE 'tps from last' "$log" | tail -1 | tr ',' ';' || true)
  (echo stop >&3) 2>/dev/null || true; w=0; while kill -0 "$pid" 2>/dev/null && [ "$w" -lt 90 ]; do sleep 2; w=$((w+2)); done
  kill "$pid" 2>/dev/null || true; exec 3>&-; wait "$pid" 2>/dev/null || true
  # CSV: engage/tps are quoted (commas safe), but embedded " must double.
  engage_csv=${engage//\"/\"\"}; tps_csv=${tps//\"/\"\"}
  row="$(date -Is),$1,$2,$HEAP,${boot:-FAIL},$peak,$idle_rss,\"$engage_csv\",\"$tps_csv\""
  printf '%s\n' "$row" >> "$OUT"
  printf '%s\n' "$row" >> "$CURRENT_CSV"
  echo "RESULT order=$1 $2 boot=${boot:-FAIL}s idle=$((idle_rss/1024))MB peak=$((peak/1024))MB engage=$engage"
  rm -rf "$work"
}
order=0
for i in $(seq 1 "$RUNS"); do
  # Alternate starting condition each pair to cancel drift/order bias.
  if [ $((i % 2)) = 1 ]; then order=$((order+1)); run_once $order off; order=$((order+1)); run_once $order on
  else order=$((order+1)); run_once $order on; order=$((order+1)); run_once $order off; fi
done
python3 - "$CURRENT_CSV" <<'PY'
import csv,statistics,sys
rows=[x for x in csv.DictReader(open(sys.argv[1]))
      if not x["engage_log"].startswith("INVALID:")
      and (("Ferrite FastMap engaged" in x["engage_log"]) if x["condition"]=="on"
           else ("Ferrite FastMap off" in x["engage_log"]))]
for c in ("off","on"):
    r=[x for x in rows if x["condition"]==c and x["boot_s"]!="FAIL"]
    if r: print(c, "n=",len(r),
      "boot_med=%.1fs"%statistics.median(float(x["boot_s"]) for x in r),
      "idle_med=%.0fMB"%(statistics.median(int(x["idle_rss_kb"]) for x in r)/1024),
      "peak_med=%.0fMB"%(statistics.median(int(x["peak_rss_kb"]) for x in r)/1024))
off=[x for x in rows if x["condition"]=="off"]; on=[x for x in rows if x["condition"]=="on"]
if off and on:
    d=(statistics.median(int(x["idle_rss_kb"]) for x in on)-statistics.median(int(x["idle_rss_kb"]) for x in off))/1024
    print("idle delta on-off = %.0fMB  gate(-20MB): %s"%(d,"PASS" if d<=-20 else "FAIL"))
PY
echo "CSV: $OUT"
if [ "$INVALID_RUNS" -gt 0 ]; then
  echo "FAIL: $INVALID_RUNS invalid run(s) without engage proof; no RAM claim" >&2; exit 4; fi
