# Chunk no-tick view distance audit — phone defaults

Date: 2026-12-28. Status: **audit + policy prototype. No Leaf
patch needed or made; the lever is existing config.** Prototype:
`prototype/src/main/java/org/dreeam/leaf/chunk/ViewDistancePolicy.java`
(pure arithmetic/clamps, no server caller).

## Verdict in one line

"No-tick view distance" as a separate Paper setting **no longer
exists** — since 1.18 it is exactly `view-distance` (chunks sent /
visible, not ticked) vs `simulation-distance` (chunks ticked) in
`server.properties`. The app default (view 6 / simulation 3) is
safe but simulation 3 is below the 4–5 range that keeps mob
spawning/farms/redstone feeling normal; **view 6 / simulation 4**
is the recommended phone default to A/B, simulation 5 only on
stronger phones. Changing the app default is an app-repo decision,
not a Leaf change — recorded here, not silently applied.

## What exists already

- Pre-1.18 Paper had `no-tick-view-distance` in paper.yml: total
  visible radius, with the inner `view-distance` ticked. In 1.18
  vanilla absorbed this: old ticked radius → `simulation-distance`,
  old no-tick total → `view-distance`, both in `server.properties`,
  default 10/10, range 3–32. Chunks between simulation and view
  radius are loaded and sent but do not tick entities/blocks.
  Source: https://63c4d43d.papermc-docs.pages.dev/paper/1.18/reference/paper-per-world-configuration
- Paper additionally auto-matches send distance to a lower client
  render distance (`chunk-loading-advanced.auto-config-send-distance`,
  default on), so a client on render 4 does not force view-6 sends.
  Leave it on.
- Per-world/per-player overrides exist (spigot.yml world-settings,
  Player/World API) — not needed for a single phone server; one
  global pair of numbers is the right granularity.

## Current app defaults (verified in app repo, read-only)

- `Models.kt`: `viewDistance = 6`, `simulationDistance = 3`
  (Advanced sliders 2..32), written to `server.properties` on
  every start; auto-TPS watcher lowers view-distance on sustained
  low TPS (floor 4).
- `docs/ARM64.md` in the app repo says "view-distance 6,
  simulation-distance 4" — **doc and code disagree** (code is 3).
  Whichever value wins the A/B below, the other place must be
  fixed so the docs stop lying.
- Note the slider floor of 2 is below the documented
  server.properties minimum of 3; values 2 may be clamped by the
  server or behave as 3. The policy prototype clamps to 3..32 and
  simulation ≤ view (simulation above view only costs CPU, as the
  app comment already says).

## Cost arithmetic (exact chunk counts, not a benchmark)

Loaded/sent chunks per player scale as (2r+1)²; ticking chunks
likewise with simulation radius:

| view / sim | sent chunks | ticking chunks | note |
|---|---|---|---|
| 6 / 3 (current) | 169 | 49 | safest; farms/mob radius small |
| 6 / 4 (recommended A/B) | 169 | 81 | +65% ticking area vs sim 3, same RAM/network |
| 6 / 5 | 169 | 121 | +147% ticking vs sim 3; stronger phones |
| 8 / 4 | 289 | 81 | +71% loaded/sent vs view 6: RAM + chunk-send CPU, same tick |
| 5 / 3 | 121 | 49 | low-end fallback (Kirin 710 class, 4 GB) |

Key point for a phone: raising simulation 3→4 costs tick CPU only
(no extra loaded chunks, no extra network), while raising view
costs RAM, chunk loading and send compression (see
`NATIVE-COMPRESSION-AUDIT.md`). So simulation 4 is the cheap
quality win; view stays 6. Simulation distance also gates mob
spawning/despawn distances and random ticks, which is why sim 3
can feel "dead" just outside the base even though TPS is fine —
that is a gameplay-feel cost, not visible in MSPT.

These counts are per player with non-overlapping areas; players
standing together share chunks. No TPS/MSPT gain or loss is
claimed from this table — it only sizes the trade.

## Recommended defaults by phone class (to A/B, not proven)

- Kirin 710 / 4 GB class (Honor 8X): view 6, simulation 4;
  fallback view 5, simulation 3 if MSPT p95 > 45 ms with players.
- 6–8 GB mid-range: view 7–8, simulation 4–5.
- Flagship: view 8–10, simulation 5–6.
- Keep auto-TPS view lowering; consider lowering simulation first
  when MSPT-bound (tick cost) and view first when RAM/send-bound —
  current watcher only lowers view, which does not fix a
  simulation-bound tick. (App-repo change, listed as next step.)

Example `server.properties` fragment (what the app already writes,
with simulation raised):

```properties
view-distance=6
simulation-distance=4
```

## Gate / next steps

- [ ] A/B on Honor 8X, same world copy, 1–4 players exploring +
      at a farm: sim 3 vs 4 vs 5 at view 6. Record MSPT p95,
      TPS, RSS, mob/farm behaviour sanity. Pick the highest sim
      holding MSPT p95 ≤ 45 ms; that becomes the app default.
- [ ] Fix app `docs/ARM64.md` vs `Models.kt` disagreement to the
      A/B winner.
- [ ] Clamp app sliders to 3..32 (or verify server behaviour at 2
      and document it); enforce simulation ≤ view in the UI.
- [ ] No Leaf patch: if a future need appears (per-player sim by
      TPS), it is a plugin/API-level feature, not a fork patch.
