# Ferrite FastMap -> Leaf: patch design (prototype, not built)

Status 2026-12-25: FastMap+FerriteConfig+FastMapHooks compile/test
 green local JDK 25 + CI paperclip builds with sources inside.
 NMS hook patch signature-accurate, exact context regen pending
 applyPatches. Ferrite not yet active in game (flag default off).
Upstream reference (text only): Leaf `ver/26.1.2`
(mcVersion/apiVersion 26.1.2, paperCommit
76d2ac758cb3abe75aceefa88207443768f585c6), FerriteCore `26.1`
(MIT, summary.md point 2 = blockstate neighbours, point 3 =
property storage, point 7 = blockstate cache).

## What vanilla does / what FastMap changes
- Vanilla: each `StateHolder` keeps a
  `Table<Property<?>, Comparable<?>, S>` of neighbour states for
  `with(property, value)`. Memory per block:
  O(states x sum(values per property)).
- Ferrite: one `FastMap` per block = flat array used as
  multi-dimensional array keyed by property-value indices.
  Neighbour lookup = integer index arithmetic. Memory O(states).
  Upstream modpack numbers (600 MB) are client/modpack, do NOT
  transfer to vanilla Leaf server. Phone estimate: idle RAM
  -20-60 MB, TPS ~unchanged. Measure, don't promise.

## File list (prototype)
New code (Leaf server, MIT-attributed Ferrite idea):
- `leaf-server/src/main/java/org/dreeam/leaf/ferrite/FastMap.java`
  flat `Object[]`/typed array + strides per property, indexOf(state),
  neighbour(stateIndex, propertyIndex, valueIndex).
- `leaf-server/src/main/java/org/dreeam/leaf/ferrite/FerriteConfig.java`
  reads Leaf config flag (below), default off.
Minecraft/NMS patches (paperweight patch files, exact names TBD
when JDK 25 + paperweight available):
- `StateHolder`: neighbour table field -> FastMap lookup when flag
  on; keep vanilla path when off (A/B + rollback).
- `StateDefinition`: build FastMap once per block after all states
  known; validate every state index round-trips.
- Config: `performance.ferrite-fastmap: false` in Leaf config,
  logged at boot (`[PatatasLeaf] Ferrite FastMap on/off`).
Tests:
- Port FerriteCore FastMapTest cases (index/neighbour math).
- Round-trip: for every vanilla blockstate, every property/value,
  `state.with(p, v).with(p, original) == state`.
- World load/save round-trip identical; redstone/doors/fluids/
  villagers soak; plugin set from PatatasMC list loads.
- A/B benchmark: BENCHMARK.md (boot, idle RSS/heap, TPS/MSPT,
  chunk load) flag on vs off, same world copy.

## Skeleton
`prototype/FastMap.java.txt` — index-math skeleton only, not
compiled, not a patch. Real patch needs generated NMS sources
(paperweight applyPatches) which needs JDK 25 + network.

## Blockers in this VM (verified 2026-12-25)
- JDK 25 now local (~/workspace/tools/jdk-25.0.5.1+2); applyPatches
  still needs Gradle/Mojang/Paper downloads + RAM (VM 7.8GB mostly used).
- Upstream checkouts are reference text only (execution-risk).
- Next step: CI/normal machine with JDK 25:
  `./gradlew applyPatches` then implement FastMap + patches,
  `./gradlew createPaperclipJar`, boot test world, A/B benchmark.
Estimates: prototype 1-2 weeks sessions, stable/app-ready
3-6 weeks, per-version rebase days.
