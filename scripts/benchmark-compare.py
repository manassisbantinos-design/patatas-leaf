#!/usr/bin/env python3
"""Compare benchmark-ab.sh CSV: medians per flag + BENCHMARK.md pass gate.
Pass: idle RSS median >=20MB lower flag-on, boot not slower >5%.
TPS/heap columns TODO-VERIFY upstream; reported, not gated."""
import csv, statistics, sys
rows = list(csv.DictReader(open(sys.argv[1] if len(sys.argv) > 1 else "benchmark-results.csv")))
def med(flag, col):
    vals = []
    for r in rows:
        if r.get("flag") != flag:
            continue
        try:  # skip "", "n/a", "BOOT_FAILED" (benchmark-ab.sh failure row), None
            vals.append(float(r.get(col)))
        except (TypeError, ValueError):
            continue
    return statistics.median(vals) if vals else None
for col in ("boot_seconds", "idle_rss_kb"):
    print(col, "off=", med("false", col), "on=", med("true", col))
rss_off, rss_on = med("false", "idle_rss_kb"), med("true", "idle_rss_kb")
boot_off, boot_on = med("false", "boot_seconds"), med("true", "boot_seconds")
if None in (rss_off, rss_on, boot_off, boot_on):
    print("INCOMPLETE: missing metrics"); sys.exit(2)
rss_gain_mb = (rss_off - rss_on) / 1024
print(f"idle RSS gain {rss_gain_mb:.1f} MB, boot {boot_off:.1f}s -> {boot_on:.1f}s")
ok = rss_gain_mb >= 20 and boot_on <= boot_off * 1.05
print("PASS" if ok else "FAIL (keep flag default off)")
sys.exit(0 if ok else 1)
