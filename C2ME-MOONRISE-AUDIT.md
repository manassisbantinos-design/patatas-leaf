# C2ME vs Moonrise audit — Patatas Leaf (2026-12-25, batch E)

Verdict: **do not port C2ME wholesale. Last, gated, delta-only.**
Leaf inherits Paper's Moonrise chunk system (Spottedleaf): async
chunk loading/generation pipeline, ticket/level scheduling, chunk
IO off main thread, Starlight-derived lighting. Local Leaf checkout
also carries chunk patches (async chunk sender 0191, chunk-key
cache 0175, faster structure-gen futures 0106, optimise
chunkUnloads 0208). So "add chunk threads" is already done.

## What C2ME adds beyond Moonrise (the only delta)
- Finer-grained parallel worldgen: density-function / noise /
  surface stages split across workers per chunk (Moonrise
  parallelises across chunks, stages mostly serial per chunk).
- Parallel IO + lighting integration with ScalableLux.
- Native math acceleration (x86-64 only upstream; **no Android
  ARM64** — phone gets Java fallback, headline gains shrink).

## Overlap / conflict
Two chunk engines cannot coexist: C2ME replaces vanilla chunk
scheduling that Moonrise already replaced. Port = reconciling
schedulers, ticket levels, unload/save ordering. Highest
world-corruption risk in the queue; plugin chunk APIs assume
Paper semantics.

## Gates before any code port (all required)
1. Benchmark proves chunk gen (not tick/RAM/IO) is the phone
   bottleneck: Chunky pregen radius run + exploration profile
   on Kirin 710 vs baseline Done 81.9s / TPS 20 / 335MB idle.
2. Seed parity: same seed = same chunk hashes with flag on/off.
3. Corruption soak: pregen + save/load round-trip + kill -9
   during gen, world reopens clean, repeatedly.
4. Ferrite/Krypton measured first (cheaper wins first).

## Estimate
Port delta-only: 4–10+ weeks. Gain est. chunk gen/pregen
+20–100% on 8-core phone **only if** it beats Moonrise in A/B;
idle TPS ~0. Licence LGPL-3.0-only (verify per-module).
Prototype here = config surface + gates only, NOT wired.

## Delta prototype (2026-12-25)
`C2meDeltaScheduler`: sections compute parallel, merge strictly in
section order; serial vs 2/4/6/8/99 workers byte-identical +
parity hash equal (C2meDeltaTest OK, JDK25). Task failure aborts
whole chunk, no partial merge. Still NOT wired into Moonrise;
gates above unchanged.

## Patch draft (2026-12-25)
`patches/0004-c2me-delta.patch`: delta-only parallel density
precompute (pure sampling, ordered merge, serial doFill unchanged,
fallback to stock on failure), triple-gated default off. Explicitly
NOT parallel doFill (shared NoiseChunk aquifer/vein state breaks
parity at section bands). Context-regen required on 26.1.2.
