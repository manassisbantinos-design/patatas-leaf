#!/usr/bin/env bash
# Synthetic dry fixture for benchmark-ab.sh / ferrite-ab.sh provenance
# columns (world,seed,engage_log,state_wiring). NO boot/A-B/heavy work:
# extracts the bench-provenance helper block from each script, feeds it
# synthetic world NBT / server.properties / boot logs, builds CSV rows
# with the scripts' own emit functions, and checks header/row shape
# against benchmark-compare.py gates (incl. legacy CSV compat).
# Run: bash scripts/test_benchmark_ab_csv.sh
set -euo pipefail
cd "$(dirname "$0")/.."
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
PASS=0; FAIL=0
ok() { PASS=$((PASS + 1)); echo "ok   $1"; }
bad() { FAIL=$((FAIL + 1)); echo "FAIL $1"; }
check() { # name expected actual
    if [ "$2" = "$3" ]; then ok "$1"; else
        bad "$1 (want '$2', got '$3')"; fi
}

bash -n scripts/benchmark-ab.sh && bash -n scripts/ferrite-ab.sh
ok "bash -n both scripts"

extract_helpers() { # script outfile
    sed -n '/^# BEGIN bench-provenance helpers/,/^# END bench-provenance helpers/p' \
        "$1" > "$2"
    [ -s "$2" ] || { echo "no helper block in $1" >&2; exit 1; }
}
extract_helpers scripts/benchmark-ab.sh "$TMP/helpers-ab.sh"
extract_helpers scripts/ferrite-ab.sh "$TMP/helpers-ferrite.sh"

# --- synthetic world: NBT seed 424242, config level-seed=999 (NBT wins)
python3 - "$TMP" <<'PY'
import gzip, os, struct, sys
tmp = sys.argv[1]
def s(x): b = x.encode(); return struct.pack('>H', len(b)) + b
def comp(name, body): return b'\x0a' + s(name) + body + b'\x00'
def lng(name, v): return b'\x04' + s(name) + struct.pack('>q', v)
# modern: root { data: { seed: 424242 } }
p = f"{tmp}/world/dimensions/minecraft/overworld/data/minecraft"
os.makedirs(p)
open(f"{p}/world_gen_settings.dat", "wb").write(gzip.compress(
    comp("", comp("data", lng("seed", 424242)))))
# legacy: root { Data: { WorldGenSettings: { seed: -777 } } }
os.makedirs(f"{tmp}/world-legacy")
open(f"{tmp}/world-legacy/level.dat", "wb").write(gzip.compress(
    comp("", comp("Data", comp("WorldGenSettings", lng("seed", -777))))))
# corrupt dat: must yield empty, never garbage/crash
os.makedirs(f"{tmp}/world-corrupt")
open(f"{tmp}/world-corrupt/level.dat", "wb").write(b"not gzip nbt")
PY
printf 'level-name=world\nlevel-seed=999\n' > "$TMP/server.properties"
printf 'level-seed=  spaced-seed \n' > "$TMP/spaced.properties"
printf 'level-seed=\n' > "$TMP/empty.properties"
cat > "$TMP/off.log" <<'EOF'
[12:00:01] [Server thread/INFO]: [PatatasLeaf] Ferrite FastMap off
[12:00:30] [Server thread/INFO]: Done (29.0s)!
EOF
cat > "$TMP/on.log" <<'EOF'
[12:01:01] [Server thread/INFO]: [PatatasLeaf] Ferrite FastMap on
[12:01:20] [Server thread/INFO]: [PatatasLeaf] Ferrite FastMap engaged: first FastMap-backed state holder wired (states=1,234, "gate" on)
[12:01:30] [Server thread/INFO]: Done (29.0s)!
EOF
printf '[x] Ferrite FastMap on\n' > "$TMP/flagonly.log"

# --- benchmark-ab helpers
# shellcheck disable=SC1091
. "$TMP/helpers-ab.sh"
check "benchmark-ab header" \
    "flag,run,boot_seconds,idle_rss_kb,heap_used,tps,log,world,seed,engage_log,state_wiring" \
    "$CSV_HEADER"
check "seed from world NBT beats config" "424242" \
    "$(extract_seed "$TMP/world" "$TMP/server.properties")"
check "seed from legacy level.dat" "-777" \
    "$(extract_seed "$TMP/world-legacy" "$TMP/empty.properties")"
check "seed config fallback (trimmed)" "spaced-seed" \
    "$(extract_seed "$TMP/no-world" "$TMP/spaced.properties")"
check "seed empty when unset (never invented)" "" \
    "$(extract_seed "$TMP/world-corrupt" "$TMP/empty.properties")"
ENG_OFF="$(extract_engage_log "$TMP/off.log")"
ENG_ON="$(extract_engage_log "$TMP/on.log")"
check "engage off line" \
    "[12:00:01] [Server thread/INFO]: [PatatasLeaf] Ferrite FastMap off" \
    "$ENG_OFF"
case "$ENG_ON" in *"Ferrite FastMap engaged"*) ok "engage on prefers engaged line" ;;
    *) bad "engage on prefers engaged line (got '$ENG_ON')" ;; esac
check "state_wiring off" "Ferrite FastMap off" "$(state_wiring_for "$ENG_OFF")"
check "state_wiring on" "Ferrite FastMap engaged" "$(state_wiring_for "$ENG_ON")"
check "state_wiring flag-only unverified" "unverified" \
    "$(state_wiring_for "$(extract_engage_log "$TMP/flagonly.log")")"
check "state_wiring missing" "missing" "$(state_wiring_for "")"
AB_FUNCS="$(declare -f extract_seed extract_engage_log state_wiring_for csv_field)"

# Rows via the script's own emit fn; world path has comma+quote on purpose.
WORLD_COL='/tmp/world, "a"'
SEED="$(extract_seed "$TMP/world" "$TMP/server.properties")"
TPS='TPS from last 1m, 5m, 15m: 20.0, 20.0, 20.0'
{
    echo "$CSV_HEADER"
    emit_csv_row false 1 30 614400 "n/a" "$TPS" "$TMP/off.log" \
        "$WORLD_COL" "$SEED" "$ENG_OFF" "$(state_wiring_for "$ENG_OFF")"
    emit_csv_row true 1 30 512000 "n/a" "$TPS" "$TMP/on.log" \
        "$WORLD_COL" "$SEED" "$ENG_ON" "$(state_wiring_for "$ENG_ON")"
} > "$TMP/results.csv"
python3 - "$TMP/results.csv" "$WORLD_COL" <<'PY' && ok "row shape: 11 fields, quoting round-trips" || bad "row shape"
import csv, sys
rows = list(csv.DictReader(open(sys.argv[1])))
assert len(rows) == 2, rows
for r in rows:
    assert None not in r and len(r) == 11, r
    assert r["world"] == sys.argv[2] and r["seed"] == "424242", r
assert rows[0]["state_wiring"] == "Ferrite FastMap off"
assert rows[1]["state_wiring"] == "Ferrite FastMap engaged"
assert 'states=1,234, "gate" on' in rows[1]["engage_log"]
PY

run_compare() { # csv -> sets RC, OUT_TXT
    set +e; OUT_TXT="$(python3 -B scripts/benchmark-compare.py "$1" 2>&1)"; RC=$?; set -e
}
run_compare "$TMP/results.csv"
check "compare gates PASS on emitted rows" "0" "$RC"
case "$OUT_TXT" in *PASS*) ok "compare prints PASS" ;; *) bad "compare PASS text: $OUT_TXT" ;; esac

# Negative: on-row without engaged wiring -> INCOMPLETE exit 2.
{
    echo "$CSV_HEADER"
    emit_csv_row false 1 30 614400 "n/a" "$TPS" l "$WORLD_COL" "$SEED" \
        "$ENG_OFF" "Ferrite FastMap off"
    emit_csv_row true 1 30 512000 "n/a" "$TPS" l "$WORLD_COL" "$SEED" \
        "$ENG_OFF" "Ferrite FastMap off"
} > "$TMP/bad-engage.csv"
run_compare "$TMP/bad-engage.csv"
check "compare rejects on-row without engaged" "2" "$RC"

# Negative: seed mismatch -> INCOMPLETE exit 2.
{
    echo "$CSV_HEADER"
    emit_csv_row false 1 30 614400 "n/a" "$TPS" l "$WORLD_COL" 424242 \
        "$ENG_OFF" "Ferrite FastMap off"
    emit_csv_row true 1 30 512000 "n/a" "$TPS" l "$WORLD_COL" 999 \
        "$ENG_ON" "Ferrite FastMap engaged"
} > "$TMP/bad-seed.csv"
run_compare "$TMP/bad-seed.csv"
check "compare rejects seed mismatch" "2" "$RC"

# Legacy compat: pre-provenance 7-column CSV still compares.
{
    echo "flag,run,boot_seconds,idle_rss_kb,heap_used,tps,log"
    echo 'false,1,30,614400,"n/a","20.0","off.log"'
    echo 'true,1,30,512000,"n/a","20.0","on.log"'
} > "$TMP/legacy.csv"
run_compare "$TMP/legacy.csv"
check "legacy CSV still PASS" "0" "$RC"

# --- ferrite-ab helpers (common fns must not drift from benchmark-ab)
# shellcheck disable=SC1091
. "$TMP/helpers-ferrite.sh"
check "ferrite common helpers identical" "$AB_FUNCS" \
    "$(declare -f extract_seed extract_engage_log state_wiring_for csv_field)"
check "ferrite header" \
    "timestamp,order,condition,heap,boot_s,peak_rss_kb,idle_rss_kb,engage_log,tps,world,seed,state_wiring" \
    "$CSV_HEADER"
{
    echo "$CSV_HEADER"
    emit_ferrite_row "2026-12-26T13:44:00+02:00" 1 on 700M 30.0 700000 \
        512000 "$ENG_ON" "$TPS" "$WORLD_COL" "$SEED" \
        "$(state_wiring_for "$ENG_ON")"
} > "$TMP/ferrite.csv"
python3 - "$TMP/ferrite.csv" "$WORLD_COL" <<'PY' && ok "ferrite row shape: 12 fields" || bad "ferrite row shape"
import csv, sys
rows = list(csv.DictReader(open(sys.argv[1])))
assert len(rows) == 1 and None not in rows[0] and len(rows[0]) == 12, rows
r = rows[0]
assert r["world"] == sys.argv[2] and r["seed"] == "424242"
assert r["state_wiring"] == "Ferrite FastMap engaged"
assert "Ferrite FastMap engaged" in r["engage_log"]
PY

# Header migration: old append-only file upgraded, rows untouched;
# unknown header refused; new/missing file handled.
printf '%s\n%s\n' "$OLD_CSV_HEADER" \
    '2026-12-25T00:00:00+02:00,1,off,700M,30,700000,614400,"Ferrite FastMap off","tps"' \
    > "$TMP/history.csv"
migrate_csv_header "$TMP/history.csv" "$CSV_HEADER" "$OLD_CSV_HEADER"
check "migration upgrades old header" "$CSV_HEADER" "$(head -n1 "$TMP/history.csv")"
check "migration keeps old row" \
    '2026-12-25T00:00:00+02:00,1,off,700M,30,700000,614400,"Ferrite FastMap off","tps"' \
    "$(tail -n1 "$TMP/history.csv")"
printf 'bogus,header\n1,2\n' > "$TMP/bogus.csv"
if migrate_csv_header "$TMP/bogus.csv" "$CSV_HEADER" "$OLD_CSV_HEADER" 2>/dev/null; then
    bad "migration refuses unknown header"
else
    ok "migration refuses unknown header"
fi
migrate_csv_header "$TMP/fresh.csv" "$CSV_HEADER" "$OLD_CSV_HEADER"
check "migration creates fresh file" "$CSV_HEADER" "$(cat "$TMP/fresh.csv")"

# --- ferrite-ab inline gate: RSS+boot+TPS, verdict in exit code ---
# Regression: gate checked RSS delta only and always exited 0, so TPS
# collapse / 2x boot printed PASS and RSS FAIL / missing side exited 0.
sed -n '/^# BEGIN bench-gate/,/^# END bench-gate/p' scripts/ferrite-ab.sh \
    | sed '1d;$d' > "$TMP/gate.py"
[ -s "$TMP/gate.py" ] || { echo "no bench-gate block" >&2; exit 1; }
python3 - "$TMP" <<'PY'
import csv, sys
cases = {  # name: [(boot_s, idle_rss_kb, tps), ...] off then on
    "gate-good":         [(30, 614400, 20.0), (31, 512000, 19.9)],
    "gate-tps-collapse": [(30, 614400, 20.0), (30, 512000, 10.0)],
    "gate-boot-slow":    [(30, 614400, 20.0), (60, 512000, 20.0)],
    "gate-rss-fail":     [(30, 614400, 20.0), (30, 614400, 20.0)],
    "gate-no-on":        [(30, 614400, 20.0)],
    "gate-tps-missing":  [(30, 614400, 20.0), (30, 512000, None)],
}
hdr = ("timestamp,order,condition,heap,boot_s,peak_rss_kb,idle_rss_kb,"
       "engage_log,tps,world,seed,state_wiring").split(",")
for name, rows in cases.items():
    with open(f"{sys.argv[1]}/{name}.csv", "w", newline="") as f:
        w = csv.writer(f); w.writerow(hdr)
        for i, (boot, rss, tps) in enumerate(rows):
            cond = "off" if i == 0 else "on"
            eng = ("Ferrite FastMap off" if cond == "off"
                   else "Ferrite FastMap engaged")
            line = "" if tps is None else (
                f"[12:00:00 INFO]: TPS from last 5s; 1m; 5m; 15m: "
                f"{tps}; {tps}; {tps}; {tps}")
            w.writerow(["t", i + 1, cond, "700M", boot, rss + 1000, rss,
                        eng, line, "/w", "1", eng])
PY
gate_check() { # case expected_rc expected_word
    local out rc=0
    out="$(python3 -B "$TMP/gate.py" "$TMP/$1.csv" 2>&1)" || rc=$?
    check "$1 rc" "$2" "$rc"
    case "$out" in *"$3"*) ok "$1 says $3" ;;
        *) bad "$1 says $3: $out" ;; esac
}
gate_check gate-good         0 PASS
gate_check gate-tps-collapse 1 FAIL
gate_check gate-boot-slow    1 FAIL
gate_check gate-rss-fail     1 FAIL
gate_check gate-no-on        2 INCOMPLETE
gate_check gate-tps-missing  2 INCOMPLETE

echo "$PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
