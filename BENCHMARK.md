# Benchmark plan — Kirin 710 (Huawei P Smart S, 4 GB)

Baseline verified 2026-12-25 (PatatasMC 0.3.0, Leaf 26.1.2,
Android OpenJDK 25): Done 81.9 s, TPS 20.0, idle Server RAM
335 MB, system free ~1061 MB, battery 39 °C.

## A/B matrix (same world copy, same plugins, charging, screen off)
1. Stock Leaf + stock Android OpenJDK (baseline)
2. Stock Leaf + Patatas Java
3. Patatas Leaf (Ferrite FastMap on) + stock Java
4. Patatas Leaf + Patatas Java
5. Fabric + Ferrite/Lithium (reference only, user rejected Fabric)

## Metrics, 3 runs each, median
- Boot: process start → Done; CDS cold vs warm separate.
- Idle: RSS after 5 min, heap after GC, system free RAM.
- Load: 1 player join, fly 500 blocks new chunks, 50 villagers,
  redstone clock; TPS/MSPT (spark), chunk load time, temp/battery.
- Soak: 1 h screen-off, wake lock held, no OOM kill.

## Pass criteria
- No world/player data change (hash region files before/after
  load-save round-trip), plugins load, TPS ≥ baseline −0.2
  (valid TPS is ≤20, the tick-rate cap; >20 = wrong column/parse,
  row invalid), idle RSS lower by ≥20 MB for Ferrite claim, boot
  not slower by >5% (median; boot is timed in whole seconds, so a
  strict not-slower gate would fail on rounding alone).
- Any regression → flag off, stock Leaf/Java remain selectable.

## Runner script (2026-12-25)
`scripts/benchmark-ab.sh --jar <leaf.jar> --world <world-copy>
[--runs 3] [--idle-seconds 300]` boots flag off then on (same world
copy each run, original untouched), records boot seconds + idle RSS
to CSV, keeps per-run logs. Heap (jcmd) and TPS (console `tps`)
capture are best-effort placeholders marked TODO-VERIFY in the
script — verify formats on the first real Patatas Leaf jar before
quoting numbers. `--dry-run` prints the plan. No run yet: no jar.
CSV provenance (2026-12-26, appended after legacy columns):
`world,seed,engage_log,state_wiring` — seed from the world's
`world_gen_settings.dat`/`level.dat` NBT, else `level-seed` config,
else empty (compare INCOMPLETE, never invented); engage/state from
boot-log grep (`Ferrite FastMap engaged`/`off`). Same columns in
`ferrite-ab.sh` (old append-only header auto-upgraded in place).
Gate check: `python3 scripts/benchmark-compare.py <csv>`; fixture:
`bash scripts/test_benchmark_ab_csv.sh` (synthetic, no boot).

## VM runner (2026-12-25)
`scripts/benchmark-vm.sh [--runs N] [--idle-seconds 30] [--heap 700M]`
— VM-only: copies the already-booted `~/workspace/patatas-leaf-test`
(cache/libraries/world present; fresh dirs fail here, Java HTTPS is
blocked) to temp per run, samples process-tree RSS every 1 s, records
boot s / peak RSS / idle RSS / TPS to `benchmark-vm-results.csv`.
`EXTRA_JAVA_FLAGS="-Dpatatas.ferrite-fastmap=true"` for flag-on runs.
First verified run 2026-12-25 (x86_64 VM, JDK 25, Xmx700M, existing
world): boot 36.0 s wall (Done 32.8 s), peak RSS 688 MB, idle RSS
686 MB after 20 s, TPS 20.0. VM numbers are not phone numbers —
Kirin baseline above stays the claim gate.

## Lithium candidates
See LITHIUM-BENCHMARK-PLAN.md — profile-first A/B per candidate
(fluid, collisions, tick scheduler, pathing), pass gate MSPT p95
>=5% + exact parity, else drop. No port before hotspot proof.
