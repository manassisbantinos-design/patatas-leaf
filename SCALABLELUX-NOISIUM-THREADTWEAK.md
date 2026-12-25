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
- Gain est. worldgen +1-5% overall. Time est. 1-2 wks.
  Best small patch of the three; do first.

## 0007 ThreadTweak (MIT)
- App already caps 7/8 cores; Leaf executor sizing exists.
  Delta: config surface for worker counts/priorities.
- Android caveat: Java priorities map weakly to nice/cgroups;
  measure on Kirin 710, desktop results may not transfer.
- Prototype: `threadtweak/ThreadTweakConfig` workers=cores-1.
- Gain est. TPS +0-5%, can hurt. Time est. days. Benchmark-gated.

## Order
Noisium (small, parity-gated) -> ThreadTweak (cheap config) ->
ScalableLux (only with C2ME decision, format-compat proof first).
