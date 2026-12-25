# Patatas Leaf fork — prototype plan (Ferrite FastMap first, all boosts inside)

## Step 0 — baseline (before any patch)
- Boot stock Leaf 26.1.2 on desktop + test phone world copy.
- Record idle RSS, heap after GC, TPS, boot time. Phone reference:
  ~335 MB idle RSS, TPS 20.0 (PatatasMC 0.3.0, Huawei P Smart S).

## Step 1 — smallest safe patch: blockstate neighbours
- `leaf-server/src/main/java/org/dreeam/leaf/ferrite/FastMap.java`
  (MIT-attributed port of the FerriteCore idea: per-block
  multi-dimensional array keyed by property-value indices).
- Minecraft patch: `StateHolder` neighbour table + `with(...)`,
  `StateDefinition` map construction. Config flag
  `performance.ferrite-fastmap`, default off.
- Port FerriteCore `FastMapTest` cases; add neighbour round-trip
  test over every vanilla blockstate.
- Success = boots, world load/save round-trip identical, idle heap
  measurably lower (estimate 20–60 MB), TPS unchanged.

## Step 2 — only if Step 1 measures well
- Property-storage map replacement (FerriteCore point 3).
- VoxelShape interning in blockstate cache (point 7).
- Skip ThreadingDetector (upstream ships it disabled).

## Step 3 — ship criteria for PatatasMC
- Soak test: redstone/doors/fluids/villagers world, 24 h, no
  state-transition bugs; plugin set from the app list loads.
- Rebase process documented for the next Leaf/Minecraft version.
- Only then: app downloads Patatas Leaf build (checksum-verified),
  stock Leaf remains selectable. Never bundle FerriteCore jar into
  Leaf plugins — it is a mod, not a plugin.

## Estimates
- Prototype (Step 1): 1–2 weeks of sessions.
- Stable/app-ready: 3–6 weeks. Per-version rebase: days.
- Gain: RAM only, estimate 5–15% idle heap; TPS ~unchanged.

## Status 2026-12-25 (batch advance)
- [x] FastMap + FerriteConfig hardened (builder, helpers, estimate,
      config parse) in `prototype/`
- [x] Tests expanded (large/overflow/round-trip/memory/config);
      Python mirror-test green, Java compile+tests green local JDK 25.0.5.1 (FastMap 62179 checks, FastMapHooks/ThreadTweak/Noisium OK) + CI
- [x] Patch draft -> `patches/0001-ferrite-fastmap.patch`
      (new files apply-verified; NMS context regen still required)
- [x] `scripts/benchmark-ab.sh` written (dry-run only; heap/TPS
      capture TODO-VERIFY on first real jar)
- [x] FastMapHooks glue (NMS-free, unit-tested) + signature-accurate
      StateHolder/StateDefinition patch hunks (Ferrite 26.1 mixin points:
      setValueInternal/initializeNeighbors/createMulti+SinglePropertyStates)
- [ ] applyPatches session: regenerate exact NMS context, apply 0315
      feature patch, createPaperclipJar, boot test world
- [ ] Early-boot gate: -Dpatatas.ferrite-fastmap=true (StateDefinitions
      build before Leaf config loads; config flag alone is too late)
- [ ] Every-blockstate round-trip + world save/load identical
- [ ] A/B benchmark flag on/off (BENCHMARK.md criteria)
- [x] Manassis full authorization + GitHub repo/push/CI (2026-12-25)

## Boost queue beyond Ferrite (2026-12-25, see BOOST-ROADMAP.md)
- [ ] Lithium audit: 18 patches already in Leaf; port only proven gaps
- [ ] 0002 Krypton network delta (Paper already carries much of it)
- [ ] 0003 ModernFix server subset only (modpack/client wins don't transfer)
- [ ] 0004 C2ME chunk multithread last: overlaps Moonrise, highest risk,
      4-10+ wks est., only if chunk gen proven phone bottleneck
- [ ] 0005 ScalableLux parallel-light delta audit (Starlight already in Paper/Leaf)
- [ ] 0006 Noisium worldgen patch + seed-parity test
- [ ] 0007 ThreadTweak-style executor/priority config (default unchanged)
- [ ] 0008 AllTheLeaks vanilla-common leak audit only
- [x] ImmediatelyFast assessed: client-only rendering, skipped server-side
