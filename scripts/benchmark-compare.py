#!/usr/bin/env python3
"""Compare benchmark-ab.sh CSV: medians per flag + BENCHMARK.md pass gate.
Pass: idle RSS median >=20MB lower flag-on, boot not slower >5%,
and (when a tps column exists) TPS median >= baseline - 0.2.

Validity gates (a row failing any is excluded; a side with no valid
row is INCOMPLETE exit 2, never PASS):
- boot_seconds / idle_rss_kb: finite and > 0 (inf/-inf/nan/<=0 would
  otherwise fake an infinite RSS gain).
- tps, when the column exists: finite, > 0 and <= 20 (the tick-rate
  cap; >20 means a wrong column/parse, e.g. MSPT or a percent, and
  previously passed the TPS gate trivially). Accepts a plain number
  or a raw console line ("TPS from last 1m, 5m, 15m: 20.0, ...",
  first value after the colon); "n/a"/empty rows do not count.
- world + seed, when either column exists: both required, and every
  counted row must share the same non-empty world and seed (same
  world copy / seed for off and on). Legacy CSVs without the columns
  still compare, but provenance is then unverified.
- at least 3 distinct valid rows per side (3-run median protocol;
  duplicated rows count once).
- engage_log / state_wiring, when present: EVERY such column must
  agree - flag-on rows contain "Ferrite FastMap engaged" (FastMap-
  backed State wiring proof) and no "Ferrite FastMap off", flag-off
  rows the reverse. Both phrases in one field, or the two columns
  disagreeing (stale/concatenated log), is not proof.
"""
import csv, math, re, statistics, sys
path = sys.argv[1] if len(sys.argv) > 1 else "benchmark-results.csv"
try:
    with open(path, newline="") as f:
        reader = csv.DictReader(f)
        cols = set(reader.fieldnames or [])
        rows = list(reader)
except OSError as e:
    print(f"ERROR: cannot read {path}: {e.strerror or e}", file=sys.stderr)
    sys.exit(2)

def num(value):
    """Finite float > 0, else None (rejects inf/-inf/nan/<=0/junk)."""
    try:
        v = float(value)
    except (TypeError, ValueError):
        return None
    return v if math.isfinite(v) and v > 0 else None

def tps_num(value):
    """TPS from a plain number or raw 'tps' console line, else None.

    Capped at 20: TPS cannot exceed the tick rate, so e.g. 200 is a
    wrong-column/parse error, not a perfect score - finite-only
    checking let it PASS the >= baseline-0.2 gate trivially.
    """
    v = num(value)
    if v is None and isinstance(value, str) and ":" in value:
        # Value is after the LAST colon: real lines carry a
        # "[19:13:43 INFO]:" timestamp, and splitting on the first
        # colon parsed the minute (13) as TPS, hiding a collapse.
        m = re.search(r"[-+0-9.eE]+|[-+]?inf|nan", value.rsplit(":", 1)[1],
                      re.IGNORECASE)
        if m:
            v = num(m.group(0))
    return v if v is not None and v <= 20.0 + 1e-9 else None

def valid_rows(flag):
    out = []
    for r in rows:
        if r.get("flag") != flag:
            continue
        boot, rss = num(r.get("boot_seconds")), num(r.get("idle_rss_kb"))
        if boot is None or rss is None:
            continue
        tps = tps_num(r.get("tps")) if "tps" in cols else None
        if "tps" in cols and tps is None:
            continue
        # All engage-proof columns present must agree, with no
        # contradictory opposite phrase (previously only the first
        # column was read and an on row could carry off+engaged).
        bad_engage = False
        for engage_col in ("engage_log", "state_wiring"):
            if engage_col not in cols:
                continue
            log = r.get(engage_col) or ""
            want, forbid = (("Ferrite FastMap engaged",
                             "Ferrite FastMap off") if flag == "true"
                            else ("Ferrite FastMap off",
                                  "Ferrite FastMap engaged"))
            if want not in log or forbid in log:
                bad_engage = True
                break
        if bad_engage:
            continue
        out.append((boot, rss, r, tps))
    return out

off, on = valid_rows("false"), valid_rows("true")

# BENCHMARK.md protocol is 3 runs each, median. A single lucky run
# per side (or the same row pasted 3x) is not a median and must not
# PASS: require >=3 DISTINCT valid metric tuples per side.
def distinct(valid):
    seen, out = set(), []
    for v in valid:
        key = (v[0], v[1], v[3])
        if key not in seen:
            seen.add(key); out.append(v)
    return out

off, on = distinct(off), distinct(on)
if len(off) < 3 or len(on) < 3:
    print(f"INCOMPLETE: need >=3 distinct valid runs per side "
          f"(off={len(off)} on={len(on)}); 1-run medians do not PASS")
    sys.exit(2)

# Same world/seed across every counted row, when provenance is recorded.
if cols & {"world", "seed"}:
    pairs = {(r.get("world"), r.get("seed")) for _, _, r, _ in off + on}
    if len(pairs) != 1 or not all(next(iter(pairs), (None, None))):
        print("INCOMPLETE: world/seed mismatch or missing "
              f"(counted pairs: {sorted(map(str, pairs))})")
        sys.exit(2)

def med(valid, idx):
    vals = [v[idx] for v in valid if v[idx] is not None]
    return statistics.median(vals) if vals else None

for col, idx in (("boot_seconds", 0), ("idle_rss_kb", 1)):
    print(col, "off=", med(off, idx), "on=", med(on, idx))
rss_off, rss_on = med(off, 1), med(on, 1)
boot_off, boot_on = med(off, 0), med(on, 0)
if None in (rss_off, rss_on, boot_off, boot_on):
    print("INCOMPLETE: missing metrics"); sys.exit(2)
rss_gain_mb = (rss_off - rss_on) / 1024
tps_off, tps_on = med(off, 3), med(on, 3)
print(f"idle RSS gain {rss_gain_mb:.1f} MB, boot {boot_off:.1f}s -> {boot_on:.1f}s")
# BENCHMARK.md: TPS >= baseline - 0.2. Finite-only checking let a
# collapsed on-TPS (e.g. 10 vs 20) PASS on RSS gain alone.
tps_ok = tps_off is None or tps_on >= tps_off - 0.2 - 1e-9
if tps_off is not None:
    print(f"tps {tps_off:.1f} -> {tps_on:.1f} (gate >= baseline-0.2: "
          f"{'ok' if tps_ok else 'FAIL'})")
ok = rss_gain_mb >= 20 and boot_on <= boot_off * 1.05 and tps_ok
print("PASS" if ok else "FAIL (keep flag default off)")
sys.exit(0 if ok else 1)
