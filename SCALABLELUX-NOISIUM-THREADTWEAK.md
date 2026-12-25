# Batch B audit — ScalableLux / Noisium / ThreadTweak (2026-12-25)

Honest status: config surfaces + unit tests only. None wired into
Leaf engines yet. Default off everywhere. No gain claimed.

## 0005 ScalableLux (LGPL-3.0)
- Leaf/Paper light engine is Starlight-derived (Spottedleaf,
  Moonrise lineage). ScalableLux = Starlight + parallel light
  updates (RelativityMC, same stack as C2ME).
- Delta to port: parallel light-update scheduling ONLY.
  Re-porting Starlight itself = conflicts, zero gain.
- Gate: light-data format compatibility proof (world saved with
  flag on must load stock Leaf) before any default-on.
- Prototype: `scalablelux/ScalableLuxConfig` (format-compat gate,
  lightWorkers = cores-2) + integration config module.
- Gain est. chunk gen +0-30% if parallel lighting wins; idle ~0.
  Time est. 3-6 wks real port. Do after C2ME decision (same stack).

## 0006 Noisium (LGPL-3.0)
- No Leaf equivalent; small targeted worldgen-noise optimisations.
  Upstream archived; port from maintained fork.
- Gate: seed parity — same seed = identical chunk hash before/after,
  mandatory, already in `NoisiumConfig.effectiveEnabled`.
- Seed-parity prototype DONE 2026-12-25: `noisium/SeedParity`
  (vanilla x,y,z vs Noisium y,z,x + direct-index/manual counts,
  blocks+biomes+counts FNV hash) + `SeedParityTest` hooked into
  `NoisiumTest` (CI runs it): 56 chunks (8 seeds incl. MIN/MAX,
  negative/border coords, minY-64 h384) bit-identical,
  hash=a5e08df9428a7989; stateful-RNG negative control caught.
  Still NOT wired: parity must re-pass vs real Leaf sampler
  before `setParityVerified(true)` in production.
- Gain est. worldgen +1-5% overall. Time est. 1-2 wks.
  Best small patch of the three; do first.

## 0007 ThreadTweak (MIT)
- App already caps 7/8 cores; Leaf executor sizing exists.
  Delta: config surface for worker counts/priorities.
- Android caveat: Java priorities map weakly to nice/cgroups;
  measure on Kirin 710, desktop results may not transfer.
- Prototype: `threadtweak/ThreadTweakConfig` workers=cores-1.
- Android priority prototype (2026-12-25): `AndroidThreadPriority`
  role->nice (main -2, netty -1, chunk 1, worldgen/io 5,
  background 10), java-priority fallback, big/little affinity mask
  (only when big-core count known, 0=none), reflective
  `android.os.Process.setThreadPriority` applier with read-back
  clamp detection, never throws; `ThreadFactory` per role.
  Config: `android-priorities=false`, `big-cores=0` default.
  Desktop test: JAVA_PRIORITY_ONLY path green. Phone A/B still
  required: nice -2 may clamp to 0 for app threads.
- Gain est. TPS +0-5%, can hurt. Time est. days. Benchmark-gated.

## Order
Noisium (small, parity-gated) -> ThreadTweak (cheap config) ->
ScalableLux (only with C2ME decision, format-compat proof first).

## Update 2026-12-25 format gate prototype
- `scalablelux/LightFormatGate`: vanilla nibble encode/decode
  (4096 values -> 2048 bytes, index (y<<8)|(z<<4)|x), exact-length +
  round-trip identity check, FNV-1a checksum, self-test samples
  (zero/15/gradient/deterministic random).
- `ScalableLuxConfig.verifyFormat()` flips verified only on pass.
- Tests green local JDK25. Still NOT wired into light engine;
  real gate = flag-on world save loads stock Leaf.

## Update 2026-12-25 ThreadTweak patch draft
- `patches/0007-threadtweak.patch` draft written: prototype sources
  + config module as new files, ExecutorFactory hunk with real
  upstream context (Folia async pool cores-1 + BACKGROUND priority,
  gated `performance.thread-tweak.enabled=false` = stock).
- NOT applied/boot-tested. Moonrise chunk/worldgen, Netty, main-tick
  wiring = follow-up after applyAllPatches context check.
- ThreadTweakTest re-run green local JDK 25.

## Update 2026-12-25 Noisium patch draft
- `patches/0006-noisium.patch`: revives archived Leaf 0081 idea
  (removed upstream, multicore perf) with bugs fixed: fluid count
  -> tickingFluidCount (was nonEmpty++), direct write REPLACES
  setBlockState (was double-count), executor swap dropped,
  palette id resolved before storage write (resize safety).
- Gated: config performance.noisium.enabled=false AND parity
  verified vs real sampler; default = stock exactly.
- Context-regen required on 26.1.2 (no generated NMS in VM).
  Drop if <2% Chunky pregen win or any parity mismatch.

## Update 2026-12-25 ScalableLux patch draft
- `patches/0005-scalablelux.patch` draft written: prototype sources
  (config, LightFormatGate, new ParallelLightScheduler lane glue:
  same chunk = same lane, neighbour updates re-queue to owner) +
  config module as new files, light-engine wiring hunk schematic
  (Moonrise queue internals not in VM, context-regen after
  applyAllPatches, renumber after 0314).
- ParallelLightTest green local JDK 25: serial vs 1/2/4/6/8 lanes
  byte-identical synthetic grid; ScalableLuxTest re-run green.
- NOT applied/boot-tested, default off, format gate + flag-on world
  loads-stock proof required before any enable. Gain unclaimed.
