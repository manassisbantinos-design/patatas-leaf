#!/usr/bin/env python3
"""Cheap regression fixture for benchmark-compare.py validity gates.

Synthetic CSVs only: no boot/A-B. Run:
    python3 -B scripts/test_benchmark_compare.py
Covers the inf/RSS fake-PASS fix plus same world/seed, Ferrite
on/off State-wiring (engage log) and finite RSS/TPS gates.
"""
import csv
import io
import pathlib
import subprocess
import sys
import tempfile

SCRIPT = pathlib.Path(__file__).with_name("benchmark-compare.py")
ENGAGED = ("[PatatasLeaf] Ferrite FastMap engaged: first FastMap-backed "
           "state holder wired (states=1234, construction gate on)")
OFF = "[PatatasLeaf] Ferrite FastMap off"
FIELDS = ["flag", "run", "world", "seed", "boot_seconds",
          "idle_rss_kb", "tps", "engage_log"]


def row(flag, **over):
    r = {"flag": flag, "run": 1, "world": "world-copy-a",
         "seed": "424242", "boot_seconds": 30,
         "idle_rss_kb": 614400 if flag == "false" else 512000,
         "tps": "20.0", "engage_log": OFF if flag == "false" else ENGAGED}
    r.update(over)
    return r


def run(rows, fields=FIELDS):
    buf = io.StringIO()
    w = csv.DictWriter(buf, fieldnames=fields, extrasaction="ignore")
    w.writeheader()
    w.writerows(rows)
    with tempfile.NamedTemporaryFile("w", suffix=".csv",
                                     delete=False) as f:
        f.write(buf.getvalue())
        path = f.name
    p = subprocess.run([sys.executable, "-B", str(SCRIPT), path],
                       capture_output=True, text=True)
    pathlib.Path(path).unlink(missing_ok=True)
    return p.returncode, p.stdout + p.stderr


CASES = [
    # (name, rows, want_exit, want_substr)
    ("valid same world/seed, wiring ok, finite RSS/TPS -> PASS",
     [row("false"), row("true")], 0, "PASS"),
    ("rss off=inf -> INCOMPLETE, no fake PASS",
     [row("false", idle_rss_kb="inf"), row("true")], 2, "INCOMPLETE"),
    ("rss on=-inf -> INCOMPLETE",
     [row("false"), row("true", idle_rss_kb="-inf")], 2, "INCOMPLETE"),
    ("rss on=nan -> INCOMPLETE",
     [row("false"), row("true", idle_rss_kb="nan")], 2, "INCOMPLETE"),
    ("rss on=0 -> INCOMPLETE",
     [row("false"), row("true", idle_rss_kb=0)], 2, "INCOMPLETE"),
    ("boot on=inf -> INCOMPLETE",
     [row("false"), row("true", boot_seconds="inf")], 2, "INCOMPLETE"),
    ("tps off=inf -> INCOMPLETE",
     [row("false", tps="inf"), row("true")], 2, "INCOMPLETE"),
    ("tps on=nan -> INCOMPLETE",
     [row("false"), row("true", tps="nan")], 2, "INCOMPLETE"),
    ("tps raw console line finite -> PASS",
     [row("false", tps="TPS from last 1m, 5m, 15m: 20.0, 20.0, 20.0"),
      row("true", tps="TPS from last 1m, 5m, 15m: 19.9, 20.0, 20.0")],
     0, "PASS"),
    ("seed mismatch off vs on -> INCOMPLETE",
     [row("false"), row("true", seed="999")], 2, "world/seed"),
    ("world mismatch off vs on -> INCOMPLETE",
     [row("false"), row("true", world="world-copy-b")], 2, "world/seed"),
    ("flag-on without engaged State wiring -> INCOMPLETE",
     [row("false"), row("true", engage_log=OFF)], 2, "INCOMPLETE"),
    ("flag-off with engaged log -> INCOMPLETE",
     [row("false", engage_log=ENGAGED), row("true")], 2, "INCOMPLETE"),
    ("mixed invalid+valid rows -> PASS from valid only",
     [row("false", idle_rss_kb="inf"), row("false", run=2),
      row("true", tps="n/a"), row("true", run=2)], 0, "PASS"),
    ("real FAIL still FAIL (gain <20MB), exit 1",
     [row("false"), row("true", idle_rss_kb=600000)], 1, "FAIL"),
    # BENCHMARK.md pass criteria: TPS >= baseline - 0.2. A finite but
    # collapsed on-TPS must not PASS on RSS gain alone.
    ("tps on collapse 10.0 vs 20.0 -> FAIL, no fake PASS",
     [row("false"), row("true", tps="10.0")], 1, "FAIL"),
    ("tps on drop 0.3 (19.7 vs 20.0) -> FAIL",
     [row("false"), row("true", tps="19.7")], 1, "FAIL"),
    ("tps on drop exactly 0.2 (19.8 vs 20.0) -> PASS",
     [row("false"), row("true", tps="19.8")], 0, "PASS"),
]


def main():
    failed = 0
    for name, rows, want_exit, want in CASES:
        code, out = run(rows)
        ok = code == want_exit and want in out
        if want_exit != 0 and "\nPASS" in out:
            ok = False
        print(f"{'ok  ' if ok else 'FAIL'} {name} (exit={code})")
        if not ok:
            failed += 1
            print(out)
    # Legacy CSV (no world/seed/engage columns) still compares.
    legacy = ["flag", "run", "boot_seconds", "idle_rss_kb",
              "heap_used", "tps", "log"]
    code, out = run([row("false"), row("true")], fields=legacy)
    ok = code == 0 and "PASS" in out
    print(f"{'ok  ' if ok else 'FAIL'} legacy CSV without provenance "
          f"columns -> PASS (exit={code})")
    failed += 0 if ok else 1
    # No tps column at all: TPS gate skipped, still compares.
    code, out = run([row("false"), row("true")],
                    fields=[f for f in FIELDS if f != "tps"])
    ok = code == 0 and "PASS" in out
    print(f"{'ok  ' if ok else 'FAIL'} no tps column -> PASS "
          f"(exit={code})")
    failed += 0 if ok else 1
    # Missing file: clean ERROR, exit 2, no traceback.
    p = subprocess.run([sys.executable, "-B", str(SCRIPT),
                        "/nonexistent/bench.csv"],
                       capture_output=True, text=True)
    ok = p.returncode == 2 and "ERROR: cannot read" in p.stderr
    print(f"{'ok  ' if ok else 'FAIL'} missing file -> ERROR exit 2 "
          f"(exit={p.returncode})")
    failed += 0 if ok else 1
    print(f"{len(CASES) + 3 - failed}/{len(CASES) + 3} cases passed")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
