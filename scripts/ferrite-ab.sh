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
# CSV provenance appended after legacy cols: world,seed,state_wiring
# (engage_log already existed). Seed from world NBT, else level-seed
# config, else empty; state_wiring normalized from the engage line.
# Existing append-only CSVs with the old header get the new header
# line in place (old rows keep legacy fields, new cols empty).
# Gate: idle RSS median on <= off-20MB, boot median <= off+5%,
# TPS median >= off-0.2; verdict in exit code (PASS 0/FAIL 1/INCOMPLETE 2,
# invalid engage runs still exit 4).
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
# BEGIN bench-provenance helpers (extracted by test_benchmark_ab_csv.sh)
# Provenance columns are APPENDED after the legacy columns, so old
# positional consumers and legacy CSVs keep working (compare.py reads
# by name). world = absolute source dir copied per run; seed = actual
# world seed from world_gen_settings.dat/level.dat NBT (python3
# stdlib), falling back to level-seed grep in server.properties, else
# EMPTY (never invented: compare.py then reports INCOMPLETE);
# engage_log = Ferrite FastMap line grepped from the boot log
# ('engaged' preferred, so an off run that engaged is caught);
# state_wiring = normalized engaged/off/unverified/missing phrase.
CSV_HEADER="timestamp,order,condition,heap,boot_s,peak_rss_kb,idle_rss_kb,engage_log,tps,world,seed,state_wiring"
OLD_CSV_HEADER="timestamp,order,condition,heap,boot_s,peak_rss_kb,idle_rss_kb,engage_log,tps"

# Echo one CSV field, always quoted, internal quotes doubled (RFC 4180).
csv_field() {
    local v="$1"
    v="${v//\"/\"\"}"
    printf '"%s"' "$v"
}

# Echo the seed stored in the world itself, or nothing. Modern Leaf
# keeps it as data.seed in dimensions/.../world_gen_settings.dat
# (level.dat has no seed); older worlds use Data.WorldGenSettings.seed
# or Data.RandomSeed in level.dat. Any parse failure -> empty.
extract_seed_from_world() {
    local world="$1" f seed
    command -v python3 >/dev/null 2>&1 || return 0
    for f in \
        "$world/dimensions/minecraft/overworld/data/minecraft/world_gen_settings.dat" \
        "$world/data/minecraft/world_gen_settings.dat" \
        "$world/level.dat"; do
        [ -f "$f" ] || continue
        seed="$(python3 - "$f" <<'PY'
import gzip, struct, sys
try:
    d = gzip.open(sys.argv[1], 'rb').read(1 << 24)
except Exception:
    sys.exit(0)
pos = 0
def take(n):
    global pos
    if n < 0 or pos + n > len(d):
        raise ValueError
    b = d[pos:pos + n]; pos += n; return b
def num(fmt):
    return struct.unpack(fmt, take(struct.calcsize(fmt)))[0]
def name():
    return take(num('>H')).decode('utf-8', 'replace')
found = {}
def payload(t, path):
    if t == 1: v = num('>b')
    elif t == 2: v = num('>h')
    elif t == 3: v = num('>i')
    elif t == 4: v = num('>q')
    elif t == 5: v = num('>f')
    elif t == 6: v = num('>d')
    elif t == 7: take(num('>i')); return
    elif t == 8: v = name()
    elif t == 9:
        et = num('>b'); n = num('>i')
        if n < 0 or n > 1000000: raise ValueError
        for _ in range(n): payload(et, path)
        return
    elif t == 10:
        while True:
            tt = num('>b')
            if tt == 0: break
            nm = name(); payload(tt, path + '/' + nm if path else nm)
        return
    elif t == 11: take(4 * num('>i')); return
    elif t == 12: take(8 * num('>i')); return
    else: raise ValueError(t)
    if path.rsplit('/', 1)[-1] in ('seed', 'RandomSeed') \
            and isinstance(v, int):
        found.setdefault(path, v)
try:
    t = num('>b'); name(); payload(t, '')
except Exception:
    sys.exit(0)
for p in ('data/seed', 'Data/WorldGenSettings/seed',
          'Data/RandomSeed', 'seed'):
    if p in found:
        print(found[p]); break
PY
)" || seed=""
        if [ -n "$seed" ]; then printf '%s' "$seed"; return 0; fi
    done
    return 0
}

# Echo level-seed from the first config candidate that sets it, or
# nothing. Only a fallback: for an already-generated world the NBT
# seed above is the truth, level-seed only seeds new worlds.
extract_seed_from_config() {
    local f seed
    for f in "$@"; do
        [ -f "$f" ] || continue
        seed="$(grep -m1 -E '^[[:space:]]*level-seed[[:space:]]*[:=]' "$f" \
            2>/dev/null | sed 's/^[^:=]*[:=][[:space:]]*//; s/[[:space:]]*$//' \
            | tr -d '\r' || true)"
        if [ -n "$seed" ]; then printf '%s' "$seed"; return 0; fi
    done
    return 0
}

# extract_seed <world-dir> [server.properties candidates...]
extract_seed() {
    local world="$1" seed
    shift
    seed="$(extract_seed_from_world "$world")"
    [ -n "$seed" ] || seed="$(extract_seed_from_config "$@")"
    printf '%s' "$seed"
}

# Echo the Ferrite FastMap boot-log line, or nothing. 'engaged' is
# preferred over any other Ferrite line: on an off run its presence
# must surface so compare.py rejects the row, and on an on run it is
# the State-wiring proof (a bare flag 'on' line is not).
extract_engage_log() {
    local log="$1" line=""
    [ -f "$log" ] || return 0
    line="$(grep -m1 'Ferrite FastMap engaged' "$log" 2>/dev/null || true)"
    [ -n "$line" ] || \
        line="$(grep -m1 'Ferrite FastMap' "$log" 2>/dev/null || true)"
    printf '%s' "${line%$'\r'}"
}

# Normalized wiring state; the engaged/off phrases match compare.py's
# gate substrings, so this column alone would also satisfy it.
state_wiring_for() {
    case "$1" in
        *'Ferrite FastMap engaged'*) printf 'Ferrite FastMap engaged' ;;
        *'Ferrite FastMap off'*)     printf 'Ferrite FastMap off' ;;
        '')                          printf 'missing' ;;
        *)                           printf 'unverified' ;;
    esac
}

# emit_ferrite_row timestamp order condition heap boot_s peak_rss_kb \
#                  idle_rss_kb engage_log tps world seed state_wiring
emit_ferrite_row() {
    printf '%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s
' \
        "$1" "$2" "$3" "$4" "$5" "$6" "$7" "$(csv_field "$8")" \
        "$(csv_field "$9")" "$(csv_field "${10}")" \
        "$(csv_field "${11}")" "$(csv_field "${12}")"
}

# migrate_csv_header <file> <new-header> <old-header>
# Append-only history: create with new header, upgrade an exact old
# header line in place (rows untouched), refuse unknown headers loud
# instead of appending misaligned rows.
migrate_csv_header() {
    local file="$1" new="$2" old="$3" first tmp
    if [ ! -s "$file" ]; then printf '%s
' "$new" > "$file"; return 0; fi
    first="$(head -n1 "$file")"
    [ "$first" = "$new" ] && return 0
    if [ "$first" = "$old" ]; then
        tmp="$(mktemp "$(dirname "$file")/.bench-header.XXXXXX")" || return 1
        { printf '%s
' "$new"; tail -n +2 "$file"; } > "$tmp" \
            && mv "$tmp" "$file"
        return $?
    fi
    echo "ERROR: unknown CSV header in $file: $first (rotate it manually)" >&2
    return 1
}
# END bench-provenance helpers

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
# Same source server dir copied every run: provenance resolved once.
WORLD_COL="$(cd "$SERVER_DIR" && pwd)"
SEED="$(extract_seed "$SERVER_DIR/world" "$SERVER_DIR/server.properties")"
[ -n "$SEED" ] || echo "WARN: seed not found in world NBT or level-seed config; seed column empty" >&2
echo "plan: runs/cond=$RUNS heap=$HEAP idle=${IDLE}s jar=$JAR out=$OUT tmp=$TMP_PARENT"
echo "provenance: world=$WORLD_COL seed=${SEED:-<empty>}"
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
migrate_csv_header "$OUT" "$CSV_HEADER" "$OLD_CSV_HEADER" || exit 2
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
  local work log fifo pid start boot="" peak=0 idle_rss=0 waited=0 flags="" row state_wiring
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
  engage=$(extract_engage_log "$log" | sed 's/.*] //')
  state_wiring=$(state_wiring_for "$engage")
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
  row="$(emit_ferrite_row "$(date -Is)" "$1" "$2" "$HEAP" \
      "${boot:-FAIL}" "$peak" "$idle_rss" "$engage" "$tps" \
      "$WORLD_COL" "$SEED" "$state_wiring")"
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
# Gate verdict lives in the exit code too (extracted by
# test_benchmark_ab_csv.sh): PASS 0 only if RSS delta <=-20MB AND boot
# median <= off+5% AND TPS median >= off-0.2 (header/BENCHMARK.md);
# FAIL 1; INCOMPLETE 2 when a side has no valid row. Previously only
# RSS was checked and the script exited 0 even on FAIL/missing side.
GATE_RC=0
python3 - "$CURRENT_CSV" <<'PY' || GATE_RC=$?
# BEGIN bench-gate
import csv,math,re,statistics,sys
def num(v):
    try: v=float(v)
    except (TypeError,ValueError): return None
    return v if math.isfinite(v) and v>0 else None
def tps(v):
    # Raw line: "[12:00:00 INFO]: TPS from last 5s; 1m; 5m; 15m: 20.0; .."
    # value is after the LAST colon (first colons are the timestamp).
    if isinstance(v,str) and ":" in v:
        m=re.search(r"[-+0-9.eE]+",v.rsplit(":",1)[1])
        return num(m.group(0)) if m else None
    return num(v)
sides={}
for x in csv.DictReader(open(sys.argv[1])):
    c=x.get("condition")
    if c not in ("off","on") or x["engage_log"].startswith("INVALID:"):
        continue
    if ("Ferrite FastMap engaged" in x["engage_log"]) != (c=="on"):
        continue
    if c=="off" and "Ferrite FastMap off" not in x["engage_log"]:
        continue
    boot,rss,t=num(x.get("boot_s")),num(x.get("idle_rss_kb")),tps(x.get("tps"))
    if None in (boot,rss,t):
        continue
    sides.setdefault(c,[]).append((boot,rss,num(x.get("peak_rss_kb")) or 0,t))
for c in ("off","on"):
    r=sides.get(c,[])
    if r: print(c,"n=",len(r),
      "boot_med=%.1fs"%statistics.median(v[0] for v in r),
      "idle_med=%.0fMB"%(statistics.median(v[1] for v in r)/1024),
      "peak_med=%.0fMB"%(statistics.median(v[2] for v in r)/1024),
      "tps_med=%.1f"%statistics.median(v[3] for v in r))
if not sides.get("off") or not sides.get("on"):
    print("INCOMPLETE: no valid off/on rows (engage/boot/rss/tps)"); sys.exit(2)
med=lambda c,i: statistics.median(v[i] for v in sides[c])
d=(med("on",1)-med("off",1))/1024
rss_ok,boot_ok=d<=-20,med("on",0)<=med("off",0)*1.05
tps_ok=med("on",3)>=med("off",3)-0.2-1e-9
print("idle delta on-off = %.0fMB (gate <=-20MB: %s), boot %.1fs->%.1fs "
      "(gate <=+5%%: %s), tps %.1f->%.1f (gate >=baseline-0.2: %s)"
      %(d,"ok" if rss_ok else "FAIL",med("off",0),med("on",0),
        "ok" if boot_ok else "FAIL",med("off",3),med("on",3),
        "ok" if tps_ok else "FAIL"))
ok=rss_ok and boot_ok and tps_ok
print("PASS" if ok else "FAIL (keep flag default off)")
sys.exit(0 if ok else 1)
# END bench-gate
PY
echo "CSV: $OUT"
if [ "$INVALID_RUNS" -gt 0 ]; then
  echo "FAIL: $INVALID_RUNS invalid run(s) without engage proof; no RAM claim" >&2; exit 4; fi
exit "$GATE_RC"
