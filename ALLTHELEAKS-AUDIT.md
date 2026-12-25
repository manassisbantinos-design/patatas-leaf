# AllTheLeaks audit (0008) — Patatas Leaf

Upstream: pietro-lopes/AllTheLeaks, MIT, Forge 1.20.1 / NeoForge 1.21.1.
Fixes memory leaks in specific mods + (Neo)Forge + a few vanilla-common
items, via mixins, until upstream fixes land.

## Verdict for Leaf (Paper, no Forge mods)
- **Mod-specific fixes: n/a.** Leaf runs Bukkit/Paper plugins, not
  Forge/NeoForge mods (AE2, Create, JEI, JourneyMap, GeckoLib...).
  None of those classes exist in the paperclip jar. Porting them = 0 gain.
- **(Neo)Forge fixes: n/a.** FakePlayer advancement listeners, packet
  listener cleanup on stop, listener-cache regeneration are Forge
  internals; Paper has its own player/listener lifecycle.
- **Vanilla-common candidates only:**
  1. ResourceLocation / ingredient deduplication (upstream feature,
     default OFF, "test if worth it") — overlaps Ferrite FastMap +
     ModernFix subset already in queue; measure after Ferrite, do not
     duplicate. Risk: identity (`==`) assumptions in plugins.
  2. Weak-reference / clear-on-unload patterns for caches keyed by
     world/entity/player — general pattern, applies to Leaf/plugin
     caches. This is the portable idea, not the code.
  3. Long-uptime leak detection (upstream logs every ~10 min) — as a
     soak-test slope check, not a runtime feature for kids' phones.

## Gain estimate (phone, honest)
Short sessions: ~0. Long uptime (24h soak, village server): RAM
stability, avoiding slow growth -> OOM on 700MB heap. No TPS claim.

## Prototype (this batch)
`alltheleaks/LeakGuardConfig.java`: pure policy, default off.
- Bounded cache size from heap fraction (clamp).
- Clear-on-world-unload / server-stop gate.
- Soak slope: MB/hour growth above threshold after warm-up = leak suspect.
Integration config module `performance.alltheleaks`, not wired into
Leaf caches yet. Wiring gate: 24h soak on Kirin 710 shows growth
without it; otherwise drop (roadmap rule).

## Patch draft 0008 (2026-12-25)
`patches/0008-alltheleaks.patch` + `alltheleaks/LeakGuardWiring.java`
(clear-hook registry, bounded pool policy, soak sampler; tests
AllTheLeaksTest + LeakGuardWiringTest green JDK 25). Real anchor:
Leaf `NodeEvaluatorCache` return pool is an unbounded deque per
feature — capped via keepPooled when enabled, stock when off.
World-unload/stop call site pending generated-source context
(apply-*-nms.py route). Not applied/boot-tested; 24h soak gates
default-on, else drop.
