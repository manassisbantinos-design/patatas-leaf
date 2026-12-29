# Patatas Leaf fork — all boosts inside one fork

**Patatas Leaf** is Manassis's Leaf fork (full authorization
2026-12-25): one fork, aiming to be better than stock Leaf
(not proven yet — see Status), with every boost
ported inside — Lithium (18 patches already in Leaf, audit for
gaps), FerriteCore FastMap, Krypton network, ModernFix server
subset, C2ME chunk multithread, ScalableLux lighting, Noisium
worldgen, ThreadTweak scheduling, AllTheLeaks vanilla-common
fixes (partial only). (NOT-WIRED boosts: C2ME, ScalableLux and Noisium are
config+prototype only, NOT wired into the chunk/light/worldgen
engines yet: default off, and `enabled=true` is currently a
no-op with a boot warn. ThreadTweak is wired (CI
`scripts/apply-core-wiring.py` -> Folia async executor pool
sizing + optional thread priority; virtual threads bypass both,
`big-cores` still has no consumer). Lithium here is audit
surface only, no tick wiring; Leaf already ships
Lithium-derived patches. AllTheLeaks is only partially wired:
`enabled=true` caps the NodeEvaluator return pool only;
clear-on-unload and soak leak detection are prototype+tests only,
with no production caller yet. All boosts default off; no gain is
proven yet.) ImmediatelyFast is client-only rendering, skipped
server-side. Paired with Patatas Java (native Android ARM
OpenJDK fork, GC tuning) in the patatas-java repo.

Original scaffold goal below, still accurate:

Goal: port FerriteCore's **server-side** RAM optimisations (FastMap
blockstate neighbours first) into a Leaf fork, so PatatasMC's Leaf
engine gets Ferrite-style RAM savings without Fabric.

**Status (as of 2026-12-26 22:44 EET): not proven usable/stable,
no proven gain (~65% usable / ~35% stable estimate, unchanged).**
Leaf head `b8e62a5` has CI #38 green (leaf-build +
fastmap-unit-test, paperclip artifact); before that `313bfbe4a74a`
CI #37 green, `b1f940e` CI #36 green. Further fixes staged
locally, unpushed (incl. the 2026-12-26 21:44 batch), are not
in CI #38 and are CI/phone-unverified. License blocker: no root
LICENSE/NOTICE yet — Manassis must choose the licence for our
Leaf code (plus copyright holder/year) before any publish.
Previous head `73eba9c` had CI #35 succeeded with artifacts
(checked 2026-12-26 13:44 EET); before that `1e2294b` CI #34
succeeded, `3b66d76` CI #33 succeeded (CI #32 succeeded at
`b388d8b`, workflow gate on the full prototype test suite).
Boosts are default-off — CI green does not mean any boost is
enabled, benchmark-proven, or phone/boot-verified as stable.
Paired Patatas Java: CI #26 green at `d8f765e5508c`; CI #25 green
at `17e0693ce88d` before that; CI #24 green
at `cbdcf5a` before that. Likewise unpublished and phone-unverified.
Nothing published.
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

## Audits 2026-12-28 (no wiring, no gain claimed)
- `NATIVE-COMPRESSION-AUDIT.md` — Paper/Leaf already carry
  libdeflate natives (Velocity/crumple) but glibc/musl aarch64
  only, no Android bionic `.so`; zstd impossible on the wire,
  region `lz4` A/B first. Gate prototype: `NativeCompressionGate`.
- `LAZY-NBT-PALETTE-AUDIT.md` — vanilla single-value palette
  already covers empty sections; mutable sharing / lazy NBT =
  corruption risk, measure heap first. Gate: `SectionSharingGate`.
- `VIEW-DISTANCE-AUDIT.md` — no-tick view distance is now
  view vs simulation distance; app 6/3, recommended A/B 6/4.
  Policy prototype: `ViewDistancePolicy`.
- 2026-12-29: `SimulationDistanceGovernor` prototype (default
  off, no server caller) — MSPT-p95 step-down of simulation
  distance with hysteresis/cooldown, closing the audit gap
  where the app watcher only lowers view-distance. Mirror-
  tested in Python; Java compile + phone A/B still pending.
- 2026-12-29: `ChunkSendThrottle` prototype (default off, no
  server caller) — MSPT-tiered per-player chunk-send cap
  (full ≤35 ms, half ≤45 ms, quarter above, floor 1/tick) to
  spread the join/teleport send burst; delay only, queue order
  untouched. Mirror-tested in Python; Java compile + phone
  A/B (join time vs MSPT p95) still pending.
- 2026-12-29: `AutosaveStaggerPolicy` prototype (default off,
  no server caller) — deterministic per-chunk autosave slot
  (splitmix64) spreading the stock save burst over the whole
  interval; once per interval per chunk, crash-loss bound
  unchanged. Mirror-tested in Python; Java compile + phone
  A/B (worst tick at autosave boundary) still pending.
- 2026-12-29: `ThermalShedPolicy` prototype (default off, no
  server caller) — battery-temperature shed levels capping
  simulation distance (enter 42/45 C, exit 40/43 C hysteresis,
  bad sensor holds level), complementing the MSPT governor on
  the throttling phone; only bites when simulation >= 4.
  Mirror-tested in Python; Java compile + phone A/B (temp +
  MSPT p95 over loaded soak) still pending.
- 2026-12-29: chunk policies now actually reach the jar:
  `chunk` package was missing from `integrate-into-leaf.sh`
  (policies compiled nowhere, no config). Added package +
  `integration/ChunkPolicies.java` (`performance.chunk.*`,
  master AND per-policy switch, both default off), compat
  guard now 10/10 and fails if any package/module drops out
  of the integrate script, integrate test (82 checks) +
  both wired into CI. Still NO engine caller: flags are a
  no-op until MSPT/chunk-send/autosave/thermal callers land
  with verified anchors; Honor A/B still gates any default.
- 2026-12-29: `ChunkPolicyCaller` seam (default off, still no
  engine anchor) — owns governor over/under counters, cooldown
  and thermal level between 1 Hz samples, combines governor +
  thermal caps by min, both-off/invalid-sample fail-closed to
  stock, delegations for send-throttle/autosave. Mirror-tested
  in Python + Java test auto-discovered by CI; anchor (MSPT
  sampler, battery temp source, apply simulation distance)
  and Honor A/B still pending, flags remain a no-op.
- 2026-12-29: `ChunkPolicyCaller` restore now stepwise (+1 per
  sample) in the active path — thermal-only cooling no longer
  jumps simulation distance (e.g. 3 -> 7) when a shed band
  lifts; shed-down and both-off stock restore stay immediate.
  Mirror + Java test cases added; still default-off, no engine
  anchor, Honor A/B pending.
- 2026-12-29: compat-guard strip fix — `check-compat-defaults.py`
  stripped comments before strings, so `//`/`/*` inside a string
  literal (e.g. a URL) hid a real `enabled = true;` after it from
  the default-off guard. Now the same single-pass scanner as
  `apply-ferrite-nms.py`; regression cases (hidden force-on fails,
  comment/string mentions pass) in `test_integrate_into_leaf.py`.
  Guard-only change: no boost, default or engine behaviour moves.
