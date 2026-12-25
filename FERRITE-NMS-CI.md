# Ferrite NMS hook: CI context-regen plan

Status 2026-12-25: `scripts/apply-ferrite-nms.py` ready + mock-proven.
Hook NOT yet in a CI paperclip; workflow edit below is the one
remaining step (parent/browser, workflow files can't be pushed via
the GitHub connector). No publish.

## Why a script, not patches/0001 as-is
`patches/0001-ferrite-fastmap.patch` NMS context lines are
placeholders. Real context exists only in paperweight-generated
sources after `applyAllPatches`. The script anchor-edits those
sources in CI: apply cleanly, or fail loud (exit 2) and dump
`ferrite-nms-context.txt` with the exact generated
StateHolder/StateDefinition method bodies = context-regen input.

Anchors (vanilla/FerriteCore-26.1-verified signatures):
- StateHolder: `protected final O owner;` field (insert
  patatasFastMap/patatasIndex + package-private
  `patatasPropertyKeys()` — propertyKeys is private, FerriteCore
  needs an @Accessor mixin for it — + `patatasClearNeighbors()`)
- `return this.neighbors[propertyIndex][valueIndex];` in
  setValueInternal -> FastMap branch when wired, vanilla otherwise
- `initializeNeighbors(S[][])` -> skip retention when
  constructionEnabled && !isSingletonState (the RAM saving)
- StateDefinition.createMultiPropertyStates return
  `ImmutableList.copyOf(states.values())` and
  createSinglePropertyStates return `builder.build()` ->
  patatasInitFastMap(states) before return (Ferrite mixin points;
  vanilla forEach/initializeNeighbors still run but retention is
  skipped, and the setter also clears neighbours as belt-and-braces)
- Helper patatasInitFastMap/patatasValueIndex appended to
  StateDefinition; builder completeness rejects wrong
  property-order/value-index mapping at boot.

Runtime gate: `-Dpatatas.ferrite-fastmap=true` at construction
(registry bootstrap precedes Leaf config load; config flag
performance.ferrite-fastmap.enabled is the logged/runtime state).
Default off = vanilla neighbours, patatasFastMap null, zero change.
Singleton (0-property) states keep vanilla neighbours.

Engagement proof (A/B): `FastMapHooks.initialize` counts wired
blocks (`engagementCount()`) and logs exactly once on the first
FastMap-backed wiring, flag-gated (off = no count, no log; boot-only,
nothing on the neighbour hot path):
`[PatatasLeaf] Ferrite FastMap engaged: first FastMap-backed state
holder wired (states=N, construction gate on)`. Grep the boot log
for `Ferrite FastMap engaged`: present = FastMap path taken, absent
on a flag-on boot = hook not wired. No apply-script anchor change
needed (signal lives in the prototype source integrate-into-leaf.sh
already copies); CI boot flag-on is the verification.

## Mock proof (local JDK 25, 2026-12-25)
Vanilla-shaped mock StateHolder/StateDefinition/Property +
prototype ferrite sources, script applied twice (idempotent):
- flag off: neighbour round-trip OK, neighbours retained
- flag on:  neighbour round-trip OK (2x3 multi + single),
  neighbours NOT retained
- drifted anchor: exit 2 + ferrite-nms-context.txt dumped
Mock != generated NMS; first CI run is the real anchor test.

## Exact workflow edit (parent, browser)
In `.github/workflows/build.yml`, leaf-build job, inside
"Apply patches + build paperclip jar" step, after
`bash ../scripts/integrate-into-leaf.sh .` add:

```yaml
          python3 ../scripts/apply-ferrite-nms.py . 2>&1 | tee -a ../leaf-build.log
```

And add an always-upload artifact for the drift context:

```yaml
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: ferrite-nms-context
          path: leaf-upstream/ferrite-nms-context.txt
          if-no-files-found: ignore
```

If anchors drift: download ferrite-nms-context, fix the one anchor
in scripts/apply-ferrite-nms.py, push (non-workflow), CI reruns.
Estimate 1-3 CI iterations.

## From CI edit to durable 0315 patch
Next free feature number after 0314 (verified in upstream Leaf
leaf-server/minecraft-patches/features). Once CI applies cleanly:
1. In the Leaf checkout after applyAllPatches + script, commit the
   generated-source edit inside `Leaf-Server` (paperweight repo,
   base = unpatched, each commit = one patch; CONTRIBUTING.md).
2. `./gradlew rebuildPatches` -> generates
   `leaf-server/minecraft-patches/features/0315-Ferrite-FastMap.patch`
   with exact context. Commit that patch into patatas-leaf as the
   durable form; script stays as the rebase/regeneration tool.
   (CI variant: do 1-2 in the workflow and upload 0315 as artifact
   for the parent to commit; CI must not push to main itself.)
3. Verify: boot flag off (Done, vanilla), boot flag on
   `-Dpatatas.ferrite-fastmap=true` (Done, no builder rejection),
   every-blockstate neighbour round-trip, world load/save,
   A/B idle RSS/TPS per BENCHMARK.md (scripts/benchmark-vm.sh
   EXTRA_JAVA_FLAGS). Only then claim RAM saving / default-on.

Estimates: CI hook inside paperclip same day as workflow edit if
anchors match (1-3 runs if drift); durable 0315 + A/B proof days;
stable/default-on still gated on soak + phone benchmark.
