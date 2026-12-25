# ModernFix wiring plan (0003, server subset)

State: policy (`ModernFixConfig`) + glue (`ModernFixWiring`) prototyped
and unit-tested, config module `ModernFixSubset` compiles into
paperclip, default **off**. Patch draft written 2026-12-25:
`patches/0003-modernfix-subset.patch` (placeholder context, do not
force-apply) + `scripts/apply-modernfix-nms.py` (Ferrite route:
anchor-edit generated `MinecraftServer.java`, import +
`onServerDone()` after Done log, idempotent, exit 2 + context dump
on drift; mock-verified apply/idempotent/drift, tests green JDK 25
at -Xmx700M). Workflow line not yet added — parent browser edit
after the Ferrite line. Durable patch = 0316 at regen (verify).
Gain est. boot −0–10%, RAM −0–5% (roadmap); drop if A/B <5%.

## Three hooks (only these — no client/model/mod-loader code)

1. **Deferred startup** — `ModernFixWiring.defer(name, task, maxHeapMb)`
   at datapack/registry warm-up call sites that are not needed before
   Done (index warm-up, recipe/tag caches). `runDeferred()` once,
   right after Done log, main thread, FIFO, failure-isolated.
   Only defers when enabled + heap ≤1GB (phone); desktop = stock.
2. **Bounded reload cache** — replace unbounded reload/datapack maps
   with `ReloadCache` (LRU, cap 5% heap clamped 8–128MB; 35MB @700MB).
   Oversize entries never cached. Cache miss = recompute, never stale:
   keys must include datapack version/hash.
3. **Trim** — `registerTrimHook(clearFn)` for reload/registry caches;
   `trimIfNeeded(freeMb, maxMb)` called on `/reload` completion and a
   slow periodic check (≥60s), never per-tick. Fires only <15% free.

## Patch steps (CI session, after applyAllPatches)

1. Grep Leaf/Paper sources for reload + datapack load call sites;
   pick ≤3 deferrable, ≤2 cache sites. No wholesale port.
2. Feature patch `0003-modernfix-subset.patch`: import glue, wrap
   call sites, all behind `ModernFixConfig.enabled()` (off = stock
   bytecode path, rollback = config flip).
3. Boot VM 700MB flag off/on ×3 runs median (BENCHMARK.md protocol):
   Done time, idle RSS, TPS. Then Kirin 710 phone A/B vs baseline
   Done 81.9s / TPS 20 / idle 335MB.
4. Gates: datapack reload correctness (recipes/tags identical),
   join + Geyser smoke, 1h soak no OOM. Gain <5% → drop, keep docs.

## Risks

- Deferring a task something pre-Done actually needs → late errors;
  mitigate: defer list explicit, failure logged, never critical path.
- Cache key without version → stale datapack data; key rule above.
- Trim clearing a cache mid-reload → only call trim after reload done.
- LGPL-3.0-only upstream: policy reimplemented, no code copied;
  keep attribution in config comments.
