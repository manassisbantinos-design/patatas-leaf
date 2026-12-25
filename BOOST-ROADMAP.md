# Patatas Leaf fork — boost roadmap, all boosts inside one fork (2026-12-25)

Goal (Manassis): a Leaf fork improved over stock Leaf, with the
boosts inside the fork — not Fabric, not mod jars in `plugins/`.
Every item below is a **mod upstream** (Fabric/NeoForge coremod,
Mixin-based). None of them can be dropped into Leaf as a jar.
Each one means: audit what Leaf/Paper already has, then port only
the missing server-side win as a paperweight NMS patch,
config-flagged, benchmark-gated. Nothing here is implemented yet
except the Ferrite FastMap prototype; this file is the honest
queue, not a claim.

Baseline to beat (phone, Kirin 710, 4 GB): stock Leaf 26.1.2,
Done 81.9 s, TPS 20.0, idle RSS ~335 MB (PatatasMC 0.3.0).
All gains below are **estimates**, measured against that baseline,
and each patch ships only if its A/B in `BENCHMARK.md` wins.

## Queue summary

| # | Boost | Server relevance | Already in Leaf/Paper? | Licence | Port difficulty / time est. | Gain est. (phone) | Main risk |
|---|---|---|---|---|---|---|---|
| 0001 | FerriteCore FastMap | High: blockstate RAM | No | MIT | Medium / prototype 1–2 wks, stable 3–6 wks | Idle RAM −20–60 MB, TPS ~0 | State-transition bugs, per-version rebase |
| — | Lithium | High: tick/AI/physics | **Yes, 18 Lithium-derived patches already in Leaf 26.1.2** | LGPL-3.0 upstream | Audit only first: days | Unknown until audit; do not double-port | Porting what exists = conflicts |
| 0002 | Krypton (network) | Medium: Netty/flush/compression | **Mostly yes**: Krypton derives from Paper + Velocity; Paper/Leaf already carry much of it | LGPL-3.0-only | Low–medium / 1–2 wks for the missing pieces | Network CPU −0–10% est., TPS +0–3% est. with players; ~0 idle | Native libdeflate/cipher need Android ARM64 bionic builds; protocol bugs break joins |
| 0003 | ModernFix (startup/RAM) | Low–medium on a vanilla-ish Leaf server; high on modpacks/client | Partly: Paper startup is already lean; no mod loading to fix | LGPL-3.0-only | Medium / 2–4 wks for server-relevant subset | Boot −0–10% est., RAM −0–5% est. on Leaf; headline 2x launch is Forge modpacks, does not transfer | Most wins are client/model/mod-loader; porting those is wasted work |
| 0004 | C2ME (chunk multithread) | High in theory: chunk gen/IO/lighting | **Partly**: Leaf/Paper chunk system is already async (Moonrise lineage); C2ME overlaps heavily | LGPL-3.0-only (some listings MIT — verify per-module before copying) | **High / 4–10+ wks**, hardest item | Chunk gen/pregen +20–100% est. on 8-core phone if it beats Moonrise; TPS ~0 idle | Thread-safety/world corruption, plugin incompatibility, native math lib is x86-64 only upstream, alpha-grade upstream |

Order by value/risk: Ferrite FastMap (0001, in progress) →
Lithium audit (no patch until gap proven) → Krypton missing
pieces (0002) → ModernFix server subset (0003) → C2ME only if
benchmarks show Moonrise chunk gen is the phone bottleneck (0004).

## Per-boost assessment

### Lithium — audit, don't re-port
Leaf 26.1.2 already contains 18 Lithium-derived patches
(verified in local checkout 2026-12-25). First step is a written
audit: list the 18, map them to upstream Lithium modules, and
name only the server-relevant modules still missing (entity/AI/
physics tick wins). A patch is written only for a proven gap,
with a TPS/MSPT A/B on an entity-heavy test world. Copying
upstream code: LGPL-3.0, keep attribution + licence notices;
Leaf binaries are GPL-3.0, compatible direction, but per-patch
licence headers still required.

### FerriteCore FastMap — 0001, in progress
See `FASTMAP-PATCH-DESIGN.md` + `patches/0001-ferrite-fastmap.patch`.
MIT, server RAM win, config flag default off. This stays first
because idle RAM is the phone's hard limit (4 GB, ~1 GB free).

### Krypton — 0002, network stack
Krypton optimizes Netty handlers, flush consolidation, packet
compression/encryption and entity tracking, deriving from
Velocity + Paper. Because Leaf inherits Paper, much of Krypton
is already inside; the port is only the delta (flush
consolidation behaviour, VarInt/packet micro-opts, spiral chunk
packet order if missing). Native compression (libdeflate) and
native cipher upstream target Linux x86-64/aarch64 glibc —
Android bionic ARM64 builds would be our own work and are
**optional, later**; Java fallback first. Gain only shows with
players connected and chunks streaming; idle TPS gain ~0.
Risk: any protocol-path bug = failed joins/Geyser breakage, so
join + Bedrock + voice-chat smoke tests gate this patch.

### ModernFix — 0003, startup/RAM subset only
ModernFix is an all-in-one modpack/client fix: launch speed,
model loading, memory trimming, bug fixes. On a Leaf server
there are no client models and no Forge mod loading, so the
headline gains do not transfer. Server-relevant subset to audit:
registry/datapack loading laziness, resource reload memory,
startup concurrency fixes that apply to vanilla code paths.
Estimate is deliberately small; if the audit finds <5% boot/RAM,
drop it and spend the time on C2ME/Ferrite instead. LGPL-3.0.

### C2ME — 0004, chunk multithreading, hardest, last
C2ME parallelizes chunk generation, IO and lighting across
cores. That is the biggest theoretical win for exploration/
pregen on an 8-core phone — and the highest risk: Leaf's chunk
system (Moonrise lineage) already does async chunk work, so
C2ME-into-Leaf is not "add threads", it is reconciling two
chunk engines. Upstream is alpha-grade, only latest Minecraft
supported, and its native math acceleration ships x86-64
binaries (no Android ARM64). Realistic scope if attempted:
port only the density-function/worldgen parallelisation ideas
that Moonrise lacks, behind a flag, with world-corruption
soak tests (pregen + save/load round-trip + Chunky radius run)
before any default-on. Estimate 4–10+ weeks; do not start
until Ferrite + Krypton are measured and chunk gen is proven
to be the bottleneck on the phone.

## Rules for every boost patch
- One patch per queue number, config flag, default off until
  A/B + soak pass; stock Leaf behaviour is the rollback.
- Licence header + upstream attribution in every ported file;
  LGPL items keep source availability (this repo is public).
- No mod jar is ever bundled into Leaf `plugins/`; no fake
  "Ferrite/Lithium inside" claim until the patch boots and
  benchmarks on the phone.
- Per-version rebase cost counts against the boost: a patch
  that cannot be rebased in days gets dropped, not force-kept.

## Added 2026-12-25 (batch 2): ScalableLux, Noisium, ThreadTweak, AllTheLeaks, ImmediatelyFast, GC

| # | Boost | Server relevance | Already in Leaf/Paper? | Licence | Port difficulty / time est. | Gain est. (phone) | Verdict |
|---|---|---|---|---|---|---|---|
| 0005 | ScalableLux (lighting) | High during chunk gen/exploration | **Mostly**: Paper/Leaf light engine is Starlight-derived (Spottedleaf); ScalableLux is Starlight + parallel light updates | LGPL-3.0-only | High / 3–6 wks for parallel-light delta | Chunk gen +0–30% est. if parallel lighting beats current; idle ~0 | Audit first; only parallel light updates are the delta, light-data format risk |
| 0006 | Noisium (worldgen noise) | Medium: new-chunk generation only | No direct equivalent; small targeted optimisations | LGPL-3.0 | Low–medium / 1–2 wks (few mixins, parity-tested) | Worldgen +1–5% est. overall (upstream claims up to ~20–30% on optimised methods, ~1.25% per-thread best case in legacy notes — conflicting, measure) | Good small patch; seed-parity test mandatory |
| 0007 | ThreadTweak (thread counts/priorities) | Low–medium: scheduling knobs | Partly: app already caps cores (7/8), Leaf executor sizing exists | MIT | Low / days (config surface, no engine rewrite) | TPS +0–5% est., system-specific; can also hurt | Cheap config patch, benchmark-gated, default = current behaviour |
| 0008 | AllTheLeaks (memory leak fixes) | Low on Leaf: fixes target (Neo)Forge + specific mods | Mostly n/a: Leaf has no Forge mod leaks; vanilla-common fixes only | MIT | Low audit / days; per-fix patches only | RAM stability over days, ~0 short-term | Audit vanilla-common fixes only; skip mod-specific ones |
| — | ImmediatelyFast | **None server-side**: client immediate-mode rendering (entities/text/HUD/maps), server unsupported upstream | n/a | LGPL-3.0 | n/a | 0 on server | **Skip for Leaf fork.** Recommend to players' clients only; never bundle server-side |
| — | JVM GC tuning | High: pause time + RAM return on 4 GB phone | App already sets G1 flags/CDS (0.3.2) | n/a (HotSpot flags) | Low / days of A/B | MSPT spikes −, TPS +0–5% est. | Lives in patatas-java docs/GC-TUNING.md + app defaults, benchmark-gated |

Notes:
- ScalableLux + C2ME are the same RelativityMC stack; if C2ME
  (0004) is ever attempted, ScalableLux parallel lighting is its
  natural pair — but both overlap Leaf's Moonrise/Starlight
  lineage, so audit-before-port applies twice.
- Noisium upstream is archived; maintained fork (NoisiumForked)
  targets newer versions. Port from the maintained fork, LGPL
  attribution, and prove 1:1 worldgen parity on fixed seeds
  before/after (same seed = same chunks hash).
- ThreadTweak on Android: Java thread priorities map weakly to
  Linux nice levels and Android cgroups may override; measure on
  the Kirin 710 phone, do not assume desktop results transfer.
- AllTheLeaks value is long-uptime RAM stability; our soak test
  (24 h) is where a vanilla-common leak fix would prove itself.
