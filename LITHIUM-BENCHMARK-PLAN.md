# Lithium candidate benchmark plan — Patatas Leaf

Date: 2026-12-25. Status: plan only, nothing ported, no gain claimed.
Context: LITHIUM-AUDIT.md — Lithium already inside Leaf 26.1.2
(15 present modules, double-port guard in LithiumAuditConfig).
Only 4 candidate gaps remain, all unproven, gain assumed ~0
until measured. This plan decides, per candidate, port or drop.

## Rule zero: profile before porting

No candidate gets code until a spark profile on stock Leaf shows
its target code in the top hotspots under a realistic load.
Leaf already covers the same territory (collision caching
0269/0270, Petal async pathfinding 0101, DAB 0082, Moonrise
fluid/block-counting work — archived fluid patches 0023/0032/
0069 in upstream were removed, likely superseded). If the
hotspot is not there, candidate is dropped, not ported.

## Common setup (all candidates)

- Device: Huawei P Smart S, Kirin 710, 4 GB. Baseline
  (2026-12-25): Done 81.9 s, TPS 20.0, idle RSS 335 MB.
- Same world copy, same plugins (Geyser/Floodgate/Chunky),
  charging, screen off, wake lock held. Heap: app dynamic
  (all free RAM), fixed for A/B pair.
- A/B: stock Leaf jar vs candidate-flag-on jar, 3 runs each,
  median. Use scripts/benchmark-ab.sh + benchmark-compare.py;
  VM runner (benchmark-vm.sh) only for smoke, never for claims.
- Metrics: MSPT p50/p95 (spark), TPS, idle+peak RSS, boot Done,
  battery temp. Entity counts fixed and logged per run.
- Parity: same seed + scripted actions, flag off vs on —
  entity positions/counts, block/fluid states, redstone timing,
  world region hash after save-load round-trip must match
  (timestamps excluded). Any mismatch = drop, no tuning retry.
- Pass gate (all must hold): MSPT p95 improves ≥5% (below =
  noise), TPS ≥ baseline −0.2, RSS not worse by >10 MB,
  parity exact, 1 h soak no OOM/crash. Fail any → drop
  candidate, record result in LITHIUM-AUDIT.md.
- Licence: Lithium LGPL-3.0 — attribution + per-patch headers
  on any ported code; keep patch isolated so it can be removed
  on rebase conflict.

## Candidate 1: entity.collisions

- Hypothesis: Lithium collision-shape/entity collision path
  beats Leaf 0269/0270 caching under dense entities.
- Workload: 200 villagers + 100 animals in 4 loaded chunks,
  fenced pens forcing constant entity-entity collision;
  second scene: 50 boats/minecarts stacked. No players moving.
- Profile target: Entity.collide / shape sweep methods.
- Parity: entity separation behaviour — final positions after
  60 s from identical spawn, pen escape count = 0 both sides.
- Effort if proven: est. 1–2 weeks port + rebase care.
- Prior: low. Leaf caching likely covers most of it.

## Candidate 2: ai.pathing

- Hypothesis: Lithium pathing-node optimisation adds on top of
  Petal async pathfinding (0101) + DAB (0082).
- Workload: 100 zombies pathing to a target through a maze
  (walls, doors, water), repeated target teleport every 30 s
  to force re-pathing. Async pathfinding on (stock config).
- Profile target: PathFinder / node evaluation on main thread
  (async worker time does not count as MSPT win).
- Parity: mobs reach target, path length/time-to-target within
  ±5%, no stuck-mob increase, no async race crashes in soak.
- Effort if proven: est. 2–4 weeks, highest conflict risk of
  the four (Petal/DAB territory).
- Prior: very low. Only if profile shows main-thread pathing.

## Candidate 3: block.fluid_state_caching

- Hypothesis: caching fluid state lookups helps water-heavy
  worlds; check first whether Moonrise already does it
  (archived Leaf fluid patches were removed upstream).
- Workload: large flowing-water farm / bubble columns /
  waterfall over 8 chunks + 50 items/entities in streams.
- Profile target: FluidState / Level.getFluidState callers.
- Parity: flow spread identical (block-state snapshot diff
  after 60 s), item transport timing ±1 tick.
- Effort if proven: est. 3–7 days, smallest candidate.
- Prior: low-medium; cheapest to test, do first.

## Candidate 4: world.tick_scheduler

- Hypothesis: Lithium scheduled-tick queue optimisation helps
  redstone/fluid-heavy worlds. Verify Leaf/Moonrise queue
  first — may already be equivalent under another name.
- Workload: redstone clock array + repeater chains +
  fluid updates, ~10k scheduled ticks/s sustained.
- Profile target: LevelTicks / scheduled tick drain.
- Parity: redstone timing exact (clock period in ticks),
  no dropped/duplicated scheduled ticks after save-load.
- Effort if proven: est. 1–3 weeks, behaviour-risk high
  (timing changes break contraptions).
- Prior: low; parity gate is the real test.

## Order and schedule (estimate)

1. Fluid caching profile + A/B — days, cheapest signal.
2. Collisions profile + A/B — days.
3. Tick scheduler code check vs Moonrise, profile only if
   delta exists.
4. Pathing last, only on profile evidence.

Total to verdict on all four: est. 1–2 weeks of benchmark
sessions (phone time is the bottleneck, not code). Expected
outcome: most/all dropped with numbers recorded — that is a
good result; it closes the Lithium question permanently.
Any survivor: one patch, flag default off, soak + plugin
smoke (Geyser join, Chunky pregen) before default-on talk.

## Recording

Per candidate append to LITHIUM-AUDIT.md: date, jar hashes,
world seed, MSPT p95 off/on (median of 3), RSS, parity
result, verdict port/drop. No numbers = no claim, ever.
