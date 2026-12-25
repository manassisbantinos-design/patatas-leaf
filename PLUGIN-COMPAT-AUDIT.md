# Patatas Leaf — plugin compatibility audit (2026-12-25)

Question: will normal Paper/Leaf plugins keep working on the fork,
boost by boost? Short answer: **yes for API plugins, by design** —
every boost is config-flagged default-off (= stock Leaf exactly),
no Bukkit/Paper API signature changes anywhere in the queue, and
no Folia merge (Folia breaks most plugins; explicitly rejected).
Risk concentrates in three plugin classes: NMS/reflection plugins,
packet/Netty plugins, and worldgen/chunk plugins. Per-boost
matrix below; gates at the end.

## Plugin classes

1. **Bukkit/Paper API only** (LuckPerms, Essentials, Vault,
   GriefPrevention, Auction, JobSystem, DynamicShop, AuthMe,
   InstantRestock, RoseStacker API side): safe under every boost.
   No API change, no event change, no scheduler change in queue.
2. **NMS / reflection / mappings** (ProtocolLib, ViaVersion NMS
   side, SkinRestorer internals, anti-cheat): risk only where a
   boost changes an NMS field/method they touch. One real case:
   Ferrite flag-on sets `StateHolder.neighbors = null` (that is
   the RAM saving). Anything reflectively reading `neighbors`
   breaks flag-on; `setValueInternal` behaviour is preserved, so
   normal blockstate use is fine. ProtocolLib/ViaVersion do not
   read blockstate neighbours — low risk, still smoke-test.
3. **Packet / Netty pipeline** (ProtocolLib, ViaVersion, Geyser,
   Floodgate, voice chat): risk = Krypton flush handler only.
   Mitigations already in KRYPTON-NETTY-WIRING.md: handler last
   outbound, PLAY-state only, never hold login/keepalive/
   disconnect, default-off = handler not installed, Geyser UDP
   untouched. Gate: Java + Bedrock join smoke before enable.
4. **Chunk / worldgen / lighting** (Chunky, squaremap, dynmap,
   custom generators, structure plugins): risk = C2ME delta,
   Noisium, ScalableLux. All three gated: Noisium needs real-
   sampler seed parity (chunk hash identical), ScalableLux needs
   vanilla light-format round-trip + stock-Leaf world load,
   C2ME delta merges in section order with abort-to-serial on
   failure. Chunky pregen is the practical test: same seed,
   flag on/off, chunk hashes equal.
5. **Folia-aware / regionised plugins**: not applicable — fork
   stays single-main-thread Leaf. Folia-only plugins will not
   run, same as stock Leaf. No change.

## Per-boost risk matrix

| Boost | API plugins | NMS plugins | Packet plugins | Worldgen plugins | Default |
|---|---|---|---|---|---|
| Ferrite FastMap 0001 | safe | neighbours-field readers break flag-on | safe | safe | off |
| Lithium (audit only) | safe | safe (already in Leaf) | safe | safe | n/a |
| Krypton flush 0002 | safe | safe | join/keepalive risk, gated | safe | off, handler absent |
| ModernFix 0003 | safe | safe | safe | datapack reload cache: stale-key risk, versioned keys | off |
| C2ME delta 0004 | safe | thread-safety if plugin hooks chunk gen | safe | parity-gated, abort-to-serial | off, triple gate |
| ScalableLux 0005 | safe | safe | safe | light format gate + stock load test | off |
| Noisium 0006 | safe | safe | safe | seed-parity gate | off |
| ThreadTweak 0007 | safe | safe | Netty priority only, no semantics | pool size cores−1 | off |
| AllTheLeaks 0008 | safe | safe | safe | safe | off, soak-gated |

## Manassis's actual plugin set (Honor server, verified boot
2026-12-23, 15 plugins)

Auction, AuthMe, Chunky, DynamicShop, Essentials, Floodgate,
Geyser, GriefPrevention, InstantRestock, JobSystem, LuckPerms,
ProtocolLib, RoseStacker, Vault, ViaVersion (+ SkinRestorer
pending). Class split: 11 API-only (safe), ProtocolLib +
ViaVersion (packet/NMS — Krypton + Ferrite smoke), Geyser +
Floodgate (Bedrock join smoke), Chunky (worldgen parity test).
No plugin in the set reads blockstate neighbours or hooks chunk
generation, so expected breakage flag-on: **none known**, pending
the smoke matrix below. App defaults (Geyser/Floodgate/Chunky
auto-install) get the same three smokes.

## Compat gates (before any boost defaults on)

1. Boot flag off = stock Leaf, full plugin set, Done + TPS 20.
2. Boot flag on, same set: no plugin errors, `/plugins` all green.
3. Java join + Bedrock (Geyser) join + voice chat, Krypton on.
4. Chunky pregen radius 500 same seed flag on/off, chunk hash
   equal (Noisium/C2ME/ScalableLux), world loads on stock Leaf.
5. Villager/trader + redstone + hopper sanity (Lithium territory
   already in Leaf; regression check only).
6. 1h soak, no OOM, RSS slope flat (AllTheLeaks gate).

Any gate fail = boost stays default-off with numbers recorded,
same rule as BENCHMARK.md. Plugin compat is never traded for a
benchmark win: a fork that breaks Geyser/Chunky/LuckPerms is
useless for the app's kids-and-friends use case.
