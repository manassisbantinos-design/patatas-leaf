# Patatas Leaf fork — all boosts inside one fork

**Patatas Leaf** is Manassis's Leaf fork (full authorization
2026-12-25): one fork, better than stock Leaf, with every boost
ported inside — Lithium (18 patches already in Leaf, audit for
gaps), FerriteCore FastMap, Krypton network, ModernFix server
subset, C2ME chunk multithread, ScalableLux lighting, Noisium
worldgen, ThreadTweak scheduling, AllTheLeaks vanilla-common
fixes. (NOT-WIRED boosts: C2ME, ScalableLux and Noisium are
config+prototype only, NOT wired into the chunk/light/worldgen
engines yet: default off, and `enabled=true` is currently a
no-op with a boot warn. ThreadTweak is wired (CI
`scripts/apply-core-wiring.py` -> Folia async executor pool
sizing + optional thread priority; virtual threads bypass both,
`big-cores` still has no consumer). Lithium here is audit
surface only, no tick wiring; Leaf already ships
Lithium-derived patches. All boosts default off; no gain is
proven yet.) ImmediatelyFast is client-only rendering, skipped
server-side. Paired with Patatas Java (native Android ARM
OpenJDK fork, GC tuning) in the patatas-java repo.

Original scaffold goal below, still accurate:

Goal: port FerriteCore's **server-side** RAM optimisations (FastMap
blockstate neighbours first) into a Leaf fork, so PatatasMC's Leaf
engine gets Ferrite-style RAM savings without Fabric.

**Status (2026-12-26): not proven usable/stable, no proven gain.**
Leaf head `b1f940edc2bd` (2026-12-26 13:44 EET push) had CI #36
completed/success with artifacts (`patatas-leaf-paperclip`,
`patatas-leaf-build-log`), verified via public GitHub REST
2026-12-26 ~15:28 EET.
Previous head `73eba9c` had CI #35 succeeded with artifacts
(checked 2026-12-26 13:44 EET); before that `1e2294b` CI #34
succeeded, `3b66d76` CI #33 succeeded (CI #32 succeeded at
`b388d8b`, workflow gate on the full prototype test suite).
Boosts are default-off — CI green does not mean any boost is
enabled, benchmark-proven, or phone/boot-verified as stable.
Paired Patatas Java head `cbdcf5a1d336`
(2026-12-26 13:44 EET push), its CI #24 was in_progress
as of ~15:28 EET (public REST) — not green yet; previous head
`96cc1ac` CI #23 completed/success with artifacts, before that
`76758f5` CI #22 succeeded (`dc8aa22` CI #21 succeeded,
CI #20 failed at the verify gate); likewise
unpublished and phone-unverified. Nothing published.
Upstream checkouts under `upstream/` (Leaf `ver/26.1.2`,
FerriteCore `26.1`, shallow clones, 2026-12-25) are reference
reading only. Repos are public on GitHub (manassisbantinos-design/patatas-leaf);
no release jar is published, no jar is bundled into the
PatatasMC app, and FerriteCore is **not** faked on Leaf.
**No publish without Manassis approval.**

Full assessment (what to port, expected gain, risks, time):
`~/workspace/patatasmc-app/docs/FERRITE-LEAF.md`. Plan: `PLAN.md`.

## Build requirements

- JDK 25 (Leaf 26.1.2), Gradle via the Leaf wrapper, network access
  for Mojang/Paper dependencies, several GB disk.
- paperweight flow: apply patches, build paperclip jar, boot test
  world, A/B idle RSS + TPS with the flag on/off.
- This VM has no JDK on PATH (verified 2026-12-25), so the fork cannot be built here yet.

## Batch update 2026-12-25 (boost priority)
- FastMap implemented: `prototype/src/main/java/org/dreeam/leaf/ferrite/FastMap.java`
  + `FerriteConfig.java` (flag `performance.ferrite-fastmap`, default off).
- Unit test: `prototype/src/test/java/org/dreeam/leaf/ferrite/FastMapTest.java`
  (plain main, no JUnit). Index math mirror-checked in Python; Java not
  compiled here (no JDK in VM).
- Patch: `patches/0001-ferrite-fastmap.patch` (converted from draft, see below) (StateHolder/
  StateDefinition integration, regenerate context after applyPatches).
- CI: `.github/workflows/build.yml` dispatch-only: FastMap unit test +
  Leaf JDK25 applyPatches/createPaperclipJar, artifact only, no publish.
- GitHub repos created by Manassis, files pushed, CI started
  2026-12-25. Full authorization for the fork project.

## Batch update 2026-12-25 (local advance, no publish)
- FastMap hardened: `Builder` (duplicate/incomplete = boot failure),
  property/value index helpers (`sizesOf`, `valueIndex`,
  `coordsForValues`), `coordsOf`/`indexOf` inverses, bounds checks on
  every entry point, overflow throws instead of wrapping, defensive
  copies, memory estimate (`estimatedBytes` /
  `vanillaNeighbourTableBytesEstimate`, order-of-magnitude only).
- FerriteConfig hardened: strict `parse` + boot-safe
  `parseOrDefault`, `applyFromMap`/`applyFromProperties`, boot line.
- Tests expanded (`FastMapTest`, plain main): builder, helpers,
  exhaustive coords round-trip, large maps (64^3, 16^5), overflow,
  memory-estimate exact values, defensive copies, config parse.
  Still NOT compiled here (no JDK in VM); index math + estimate +
  config tokens mirror-checked by `scripts/mirror_test.py`
  (87,779 checks, 2026-12-25). CI JDK 25 compile remains the gate.
- Patch draft converted to `patches/0001-ferrite-fastmap.patch`:
  paperweight-style format-patch, new files with full content
  (verified: extracted new-file diffs `git apply` cleanly and match
  `prototype/` byte-for-byte), NMS StateHolder/StateDefinition hunks
  with placeholder context marked CONTEXT-REGEN-REQUIRED — full patch
  fails closed until context is regenerated after `applyPatches`
  on JDK 25. Old `.patch.draft` removed (superseded).
- Benchmark: `scripts/benchmark-ab.sh` (flag off/on, world copy per
  run, boot time + idle RSS capture; heap via jcmd and TPS via
  console are TODO-VERIFY placeholders until a real jar exists).
  `--dry-run` verified; no benchmark has been run.
- Blockers: no JDK 25 in this VM (CI provides it), no release
  jar in the PatatasMC app yet.

## Boost roadmap (2026-12-25)
Goal: Leaf fork better than stock, boosts inside the fork:
Lithium (18 patches already in Leaf — audit first), FerriteCore
FastMap (0001, prototype), Krypton network (0002), ModernFix
startup/RAM subset (0003), C2ME chunk multithread (0004, last,
hardest). Honest per-boost assessment, licences, gain estimates
and risks: `BOOST-ROADMAP.md`. No mod jars in plugins/, nothing
faked; each patch config-flagged and benchmark-gated.
