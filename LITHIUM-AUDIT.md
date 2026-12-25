# Lithium audit — Patatas Leaf (2026-12-25, batch G)

Verdict: **Lithium is already inside Leaf. Do not re-port it.**
Local Leaf checkout (`upstream/leaf`, ver/26.1.2 line, 314 feature
patches) carries Lithium-derived patches plus vendored Lithium
common code under `leaf-server/src/main/java/net/caffeinemc/`
(inventory/hopper/tracking/sleeping-BE APIs). Any "add Lithium"
work = double-port conflicts. Only proven gaps get a patch.

## Present in Leaf (verified patch headers, 2026-12-25)

| Patch | Upstream Lithium module |
|---|---|
| 0043 | alloc.explosion_behavior (lambda/Optional alloc) |
| 0047+0048 | shapes.precompute_shape_arrays (CubePointRange) |
| 0049 | entity.fast_powder_snow_check |
| 0050 | ai.raid (boss bar in tick) |
| 0051 | gen.cached_generator_settings (sea level cache) |
| 0052 | ai.sensor.secondary_poi |
| 0169 | entity.fast_elytra_check + entity.fast_hand_swing |
| 0170 | math.fast_util (AABB/Direction/AxisCycle) |
| 0171 | cached iterate-outwards (BlockPos) |
| 0249 (+0306 equipment→array) | entity.equipment_tracking + in-world/item tracking |
| 0255 | world.combined_heightmap_update |
| 0283 | chunk.palette (faster hash palette) |
| 0307+0308 | world.block_entity_ticking.sleeping + block.hopper + inventory change/comparator tracking (Leaves port, synced to Lithium 8b706c5) |
| 0309 | hopper vanilla-behaviour fixup (temporary, upstream notes it should be replaced by Lithium solution) |

Count note: 14 patch files cite `caffeinemc` directly; with
0048/0306/0309 companions that is the "~18 Lithium-derived
patches" figure in BOOST-ROADMAP.md. Sleeping block entities +
hopper optimisation — the two biggest server wins — are in.

Also already covered by non-Lithium Leaf patches (same territory):
DAB/async pathfinding (0101, 0082), stream-removal in sensors/
villagers (0126–0144), goal-selector + sensor optimisations
(0196/0203/0257), collision-shape caching (0269/0270),
mob-spawning optimisations (0226–0230). Porting Lithium
equivalents on top = conflict, not gain.

## Candidate gaps (unproven — benchmark first, no claim)

- `entity.collisions` — Leaf has collision caching; delta unknown.
- `ai.pathing` — Petal async pathfinding already in; delta unknown.
- `block.fluid_state_caching` — checked 2026-12-25: COVERED
  (0265 fluid-state access, 0277 canHoldAnyFluid, 0045 hash).
  Drop unless profile disagrees.
- `world.tick_scheduler` — checked 2026-12-25: no LevelTicks
  patch in Leaf; only candidate with a real delta. Draft:
  `patches/0009-lithium-tick-scheduler.patch` + clean-room
  `lithium/LithiumTickScheduler.java` (bucket queue, parity
  test green 7647 checks), gated default-off, NOT wired.

Gate per candidate: entity-heavy A/B world on Kirin 710
(MSPT p95 vs baseline Done 81.9s/TPS 20/335MB idle) +
behaviour parity (same seed/actions, flag on/off). Gain est.
until then: **unknown, assume ~0**. Licence LGPL-3.0, attribution
+ per-patch headers required for any ported code.

Prototype: `lithium/LithiumAuditConfig.java` = present/candidate
registry + double-port guard + gates, default off, NOT wired
into tick paths. Integration config module mirrors Ferrite/C2me
pattern.
