# Lazy NBT + paletted-container dedup / empty-section sharing audit

Date: 2026-12-28. Status: **audit only. No wiring, no config flag,
no gain claimed.** The one prototype artifact is a pure policy
gate (`prototype/src/main/java/org/dreeam/leaf/chunk/SectionSharingGate.java`)
that encodes why mutable sharing is refused; it has no server
caller. A default-off config was considered and rejected: a flag
whose `true` path is known-unsafe is worse than no flag.

## Verdict in one line

Vanilla already does the safe half of this idea (uniform/empty
sections collapse to a single-value palette with no bit storage),
and the remaining half — sharing one **mutable** container/section
object between chunks, or deferring NBT parse past chunk load —
trades a bounded, probably small RAM saving for world-corruption
risk in exactly the code paths (save, upgrade, plugins, async
chunk threads) that are hardest to test on a phone. Measure first;
do not build yet.

## What vanilla/Leaf already do

- **Single-value palette:** a `PalettedContainer` whose 4096 entries
  are all one block state (the all-air empty section is the common
  case) uses a 0-bit single-value palette: no `long[]` bit storage
  is allocated. So an "empty section" already costs the container
  object + palette object + counts, not 4096 entries. Sharing it
  would save only those small fixed objects per empty section —
  the big array people imagine saving does not exist.
- **Palette config dedup is already upstream:** Mojang natively
  fixed chunk palette configuration duplication in 1.21.11+
  (third-party FerriteCore forks that added palette-config dedup
  skip it on 1.21.11+/26.1.2 for exactly this reason). Leaf 26.1.2
  inherits that. Re-adding dedup here would duplicate vanilla.
- **Async chunk load/save:** Paper/Moonrise already parse and
  serialize chunk NBT off the main thread. "Lazy NBT" would not
  remove that work from the tick; it would move it to first-touch,
  which is often *on* the tick (block access, entity tick, save).

## Why sharing mutable sections is corruption-prone

A chunk section is not immutable data. Mutating paths include
`setBlockState` (palette growth: single-value → indirect → direct,
bit-storage realloc), non-empty/fluid/ticking block counts, light
updates, biome container (separate container, same pattern),
heightmaps, block-entity creation, and the threading detector that
guards concurrent access. If two sections share one container:

1. Placing one block in chunk A silently edits chunk B (same
   section object) — visible corruption, and it then **saves** to
   both region entries, making it permanent.
2. Copy-on-write fixes (1) only if *every* mutation path goes
   through the COW check, including NMS internals, Leaf patches,
   and plugins reaching NMS directly. One missed path = case (1).
   There is no compile-time enforcement available in a patch fork.
3. Counts and palette-resize are part of the shared object; a COW
   that copies storage but shares counts (or vice versa) corrupts
   ticking/random-tick decisions without visible block changes.
4. Async chunk threads (Moonrise/C2ME-style) widen the race window:
   COW check-then-copy must be atomic w.r.t. another thread
   mutating the same shared section for a different chunk.

Dedup of identical **non-empty** sections has all of the above
plus a hashing cost over 4096 entries (or the packed `long[]`) on
load/save, and identical non-air sections are rare outside flat /
void / repetitive builds — the saving is workload-dependent and
unmeasured.

## Why lazy NBT is corruption-prone

Keeping raw NBT bytes and parsing on first touch sounds free, but:

1. **Save must not lose data:** an untouched lazy chunk that gets
   saved (autosave, unload) must either materialize fully or write
   the original bytes back bit-exact. Any field the server updated
   in the meantime (inhabited time, last-update tick, entity/POI
   changes in their separate files) makes "write original bytes"
   wrong, and "materialize then save" makes lazy pointless for
   that chunk while adding a second save path to get wrong.
2. **DataFixer/version upgrade** expects to transform the full tag
   tree on load; deferring parse defers (or skips) fixes, so an
   old chunk can be re-saved in a half-upgraded state.
3. **Plugin/API surface:** chunk load events, block-entity and
   entity access assume materialized data. First-touch parsing on
   the main thread reintroduces the stall async loading removed,
   at an unpredictable point inside a tick or event handler.
4. **Partial parse errors** (corrupt/truncated tag) currently fail
   at load, where Paper's chunk system can log/skip; lazy parse
   fails later, possibly mid-save, where recovery is worse.
5. The chunks where lazy would save the most (view-distance,
   no-tick ring) are already the cheapest: they are loaded but not
   ticked, and their sections are mostly single-value palettes
   (above). The RAM actually held is bounded by view distance —
   see `VIEW-DISTANCE-AUDIT.md`, which is the safe lever.

## Upper-bound arithmetic (so the idea can be killed with numbers)

Per loaded chunk column there are 24 sections (overworld height
384 / 16). Even if, say, 12 of them are all-air, sharing saves
12 × (container + palette + counts objects) per chunk — order of
a few hundred bytes per chunk, not kilobytes, because the bit
storage is already absent. At view-distance 6 (169 chunks/player)
that is tens of KB per player, against a 1.5–2 GB heap. These are
estimates from object layout reasoning, **not measurements**; the
measurement step below replaces them.

## Gate / next steps (measure, then decide)

- [ ] Heap dump or spark heap summary on the Honor 8X, Leaf
      26.1.2, view 6 / sim 4, 1 player idle + exploring: retained
      size of `PalettedContainer`, palette impls, `LevelChunkSection`,
      `CompoundTag` trees. If sections+containers are <2% of heap,
      close this idea permanently.
- [ ] Count empty (single-value air) sections per loaded chunk in
      a real PatatasMC world (debug command or heap query), to
      replace the estimate above.
- [ ] Only if that shows a real share: prototype **immutable**
      sharing for the all-air section only, with COW on first
      mutation, behind default-off flag, plus a fuzz test:
      random block edits across shared sections, save, reload,
      byte-compare region NBT vs stock Leaf on the same seed/edits.
      Any diff = drop the feature.
- [ ] Lazy NBT: no prototype unless a profile shows NBT parse is
      a top cost *after* Moonrise async load, which is not
      currently evidenced.

## Prototype in this repo

`SectionSharingGate` encodes the policy: sharing is allowed only
for provably immutable data (single-value palette + COW enforced
+ counts not shared); mutable containers, unknown palette kind,
or shared counts are refused. It is a guard rail for a future
patch, not a feature.
