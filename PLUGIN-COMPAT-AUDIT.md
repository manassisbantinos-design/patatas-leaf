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
| Lithium tick_scheduler 0009 (draft, unwired) | safe | scheduled-tick/redstone timing if ever wired, parity-gated | safe | safe | off, not wired |

## Manassis's actual plugin set (Honor server, verified boot
2026-12-23, 15 plugins)

Auction, AuthMe, Chunky, DynamicShop, Essentials, Floodgate,
Geyser, GriefPrevention, InstantRestock, JobSystem, LuckPerms,
ProtocolLib, RoseStacker, Vault, ViaVersion (+ SkinRestorer
pending). Class split: 10 API-only (safe), ProtocolLib +
ViaVersion (packet/NMS — Krypton + Ferrite smoke), Geyser +
Floodgate (Bedrock join smoke), Chunky (worldgen parity test).
No plugin in the set reads blockstate neighbours or hooks chunk
generation, so expected breakage flag-on: **none known**, pending
the smoke matrix below. App side: Geyser/Floodgate auto-install
with Bedrock on (the default), Chunky is opt-in (selected by
tap, not a default) — all three get the same smokes when present.

## Version pinning for the 15-plugin set (checklist, run on Honor)

Gap this closes: the set above is named, not pinned — no jar
versions/hashes are recorded anywhere yet, so a J-matrix PASS
would not be reproducible. No versions are invented here; every
`TBD` is filled from the actual Honor jars. Known jar sources
(from app code, `patatasmc-app` Installer.kt/Net.kt): Geyser +
Floodgate from `download.geysermc.org` — currently the
`versions/latest/builds/latest` endpoint, i.e. **unpinned by
construction**, and the app's weekly refresh can swap them;
ViaVersion, LuckPerms, EssentialsX, Vault, GriefPrevention,
AuthMe, Chunky (+ SkinRestorer) via Modrinth slugs
(`viaversion`, `luckperms`, `essentialsx`, `vault`,
`griefprevention`, `authme`, `chunky`, `skinsrestorer`), also
resolved as "latest for MC version" at install time. Sources
for Auction, DynamicShop, InstantRestock, JobSystem,
ProtocolLib, RoseStacker: **TBD — verify on Honor** (do not
guess a slug/page; record where the jar actually came from).
Note the name ambiguity to resolve first: audit says
"Essentials", app installs EssentialsX — record which one the
Honor jar really is (plugin.yml `name:` decides).

Capture, per jar, on the Honor (Termux, server stopped or not —
read-only): `ls plugins/*.jar` (`.disabled`/`.bak` listed
separately, never counted as installed), `sha256sum` of each,
and `unzip -p <jar> plugin.yml` (or `paper-plugin.yml`) fields
`name`, `version`, `api-version`. Cross-check in console:
`/version <plugin>` must match plugin.yml `version`.

| Plugin | Jar file | Version | sha256 | Source (exact build, not "latest") |
|---|---|---|---|---|
| Auction | TBD | TBD | TBD | TBD — verify on Honor |
| AuthMe | TBD | TBD | TBD | Modrinth `authme`, exact version TBD |
| Chunky | TBD | TBD | TBD | Modrinth `chunky`, exact version TBD |
| DynamicShop | TBD | TBD | TBD | TBD — verify on Honor |
| Essentials(X?) | TBD | TBD | TBD | identity + source TBD — verify on Honor |
| Floodgate | `floodgate-spigot.jar` | TBD | TBD | download.geysermc.org, exact build TBD |
| Geyser | `Geyser-Spigot.jar` | TBD | TBD | download.geysermc.org, exact build TBD |
| GriefPrevention | TBD | TBD | TBD | Modrinth `griefprevention`, exact version TBD |
| InstantRestock | TBD | TBD | TBD | TBD — verify on Honor |
| JobSystem | TBD | TBD | TBD | TBD — verify on Honor |
| LuckPerms | TBD | TBD | TBD | Modrinth `luckperms`, exact version TBD |
| ProtocolLib | TBD | TBD | TBD | TBD — verify on Honor |
| RoseStacker | TBD | TBD | TBD | TBD — verify on Honor |
| Vault | TBD | TBD | TBD | Modrinth `vault`, exact version TBD |
| ViaVersion | TBD | TBD | TBD | Modrinth `viaversion`, exact version TBD |
| SkinRestorer (pending, not installed) | — | — | — | Modrinth `skinsrestorer`; pin only once installed |

PASS criteria (all required; any miss = pinning incomplete,
J-matrix results do not count as reproducible):
1. All 15 rows filled: jar file, version, full sha256, source
   naming an exact version/build. The word "latest" anywhere
   in the Source column = FAIL.
2. Exactly one enabled jar per plugin in `plugins/` (no
   duplicate old+new pair, e.g. two LuckPerms jars); parked
   `.disabled`/`.bak` files listed but excluded.
3. plugin.yml `version` == console `/version <plugin>` for all
   15; `api-version` recorded and ≤ server MC version.
4. Essentials vs EssentialsX identity resolved from plugin.yml
   `name:`; table corrected to the real one.
5. Re-download check for the 8 known-source jars (Geyser,
   Floodgate + 6 Modrinth rows above): fetching the recorded
   exact version/build yields the recorded sha256. The 7
   TBD-source jars (incl. Essentials(X?) until its identity is
   resolved) pass only when their real origin is recorded — a
   jar of unknown origin is a FAIL, not a shrug.
6. Freeze rule: any jar change (manual update, app weekly
   Geyser/Floodgate refresh, Modrinth re-install) invalidates
   the pin AND any J-matrix PASS run under it; re-pin, then
   re-run J1+J3+J5 minimum before citing compat again.

## Geyser+Floodgate pairing rule (checklist, run on Honor/app)

Gap this closes: pinning above treats the two jars as separate
rows, but they only work as a pair — Geyser with
`remote.auth-type: floodgate` hands Bedrock identity to
Floodgate, so a skewed pair breaks Bedrock join while Java
stays fine (J3 fails, J1 passes: easy to misread as a Krypton
fail). Current app code makes skew possible by construction
(`Installer.kt ensureBedrock`): each jar is fetched
independently from its own `versions/latest/builds/latest`
endpoint, the 7-day weekly refresh is decided per jar from
that file's own mtime, and `.bak` rollback / `.disabled`
parking / restore are also per jar. Nothing records that the
two live jars were ever tested together. No versions invented
here: Geyser and Floodgate do **not** share a version scheme,
so the rule is never "versions must be equal" — pair identity
is the tuple below, filled from the actual jars.

Pair record (one line, next to the pinning table):
`geyser=<version>+<sha256> floodgate=<version>+<sha256>
fetched=<same session date> key.pem=<sha256, first 12>
auth-type=floodgate prefix=<from Floodgate config, TBD on
Honor> J3=<PASS date or UNVERIFIED>`. Versions from
`unzip -p <jar> plugin.yml` cross-checked with console
`/version Geyser` / `/version Floodgate`; `key.pem` is hashed,
never copied into docs/chat (it is the Floodgate identity key;
app already preserves it across Bedrock toggle-off).

Rules (any violation = pair invalid, J3/J4 results void):
1. Atomic fetch: both jars downloaded in the same session, or
   neither. Refreshing only the stale-mtime one (current
   per-jar weekly refresh) is exactly the skew this forbids —
   app fix queued: refresh/rollback/park/restore the pair as
   one unit, or record a new pair line + re-run J3 before
   claiming Bedrock works.
2. Atomic rollback: restoring one `.bak` (corrupt/missing
   live jar) without the other creates an untested pair;
   restore both `.bak`s, or re-fetch both, then re-run J3.
   Same for `.disabled` restore after Bedrock toggle-off:
   both restored from the same parked generation, else
   re-fetch both.
3. `key.pem` continuity: hash unchanged across refresh/
   rollback/toggle. A changed `key.pem` = new Floodgate
   identity (Bedrock UUIDs/prefix data may not match saved
   player data) — treat as a new pair, re-run J3+J4, and
   never delete/regenerate it to "fix" a join fail.
4. Config half of the pair, checked with the jars:
   `plugins/Geyser-Spigot/config.yml` has `bedrock.port:
   19132`, `remote.port` == server port, `remote.auth-type:
   floodgate` (app seed `YamlGuard.GEYSER_SEED`; a regenerated
   config without the seed silently reverts to online auth),
   and Floodgate config username-prefix recorded (J3 expects
   the `.` prefix — if config says otherwise, J3 expectation
   follows config, written before the test).
5. Skew symptoms = pair fail first, boost fail last: Bedrock
   kicked at join / "unable to connect" / Java-account prompt
   while J1 Java join is clean ⇒ check pair record + config
   half before touching Krypton/Ferrite flags. Only a
   pair-valid J3 fail counts against a boost.
6. Freeze: pair line is part of the pinning freeze above —
   any change to either jar, `key.pem`, or the config half
   invalidates J3/J4 (and J1+J3+J5 re-run minimum already
   required by pinning rule 6).

PASS: pair line complete (no `latest`, no TBD), rules 1–4
verified from files, J3 PASS recorded against that exact
tuple. Until the Honor/app pair line is filled and J3 run,
Bedrock compat status is UNVERIFIED — not "works because
both jars are latest".

## Compat gates (before any boost defaults on)

1. Boot flag off = stock Leaf, full plugin set, Done + TPS 20.
2. Boot flag on, same set: no plugin errors, `/plugins` all green.
3. Join smoke matrix below (Krypton on; repeat J1+J3+J5 with
   Ferrite+Krypton). Voice chat is NOT in the plugin set — no
   voice gate until a voice plugin is actually installed.

### Join smoke matrix (gate 3, executable)

Preconditions, checked BEFORE any client joins (a miss here is a
config fail, not a boost fail — fix and restart the matrix):
- Server port == Geyser `remote.port` (app seed pins 25565; a
  smoke server on 25566 must edit Geyser config too, or Bedrock
  fails for a reason unrelated to Krypton), `remote.auth-type:
  floodgate`, Bedrock `19132/udp` listening, `online-mode` matches
  the intended mode (cracked+AuthMe vs online) and is recorded.
- Version-pinning checklist above PASS (all 15 jars pinned);
  unpinned set = matrix invalid before it starts.
- Record exact versions: server jar sha256, Java client version,
  old-client version for J2, Bedrock client version, and the
  Geyser/Floodgate/ViaVersion/ProtocolLib/AuthMe jar versions.
  "Latest" is not a version; unrecorded = matrix invalid.
- AuthMe expectation written down first: does this config force
  `/login` on Floodgate (Bedrock) players or exempt them? Either
  is acceptable, but J3 is judged against the written expectation,
  not discovered mid-test.

| # | Client | Steps | PASS evidence |
|---|---|---|---|
| J1 | Java, server version | join → AuthMe `/register` or `/login` → move 50 blocks → chat → break+place block → disconnect → rejoin+login | spawn reached, chat echoed, block change persists after rejoin, no `Timed out`/packet exception in log |
| J2 | Java, one older version via ViaVersion (pin exact version) | same as J1 minus register | joins without "outdated client" kick; movement+chat work; ViaVersion log shows the translation, no ProtocolLib errors |
| J3 | Bedrock via Geyser 19132/udp, Floodgate (no Java account) | join → AuthMe step per pre-written expectation → move → chat → break+place → disconnect → rejoin | name carries Floodgate prefix (`.`), no Java-account prompt, chat+block work, rejoin keeps inventory/position |
| J4 | J1 + J3 simultaneously | both online: Java chats, Bedrock replies; each sees the other move; Java drops an item, Bedrock picks it up | cross-chat visible both ways, entity movement smooth (no rubber-band/freeze >2s), item transfer works |
| J5 | Java (J1 client) | console `kick <player> smoke-test`, then rejoin; then idle 10 min | client SEES reason `smoke-test` (not abrupt close — Krypton disconnect-flush risk), rejoin OK, no keepalive `Timed out` in 10 min idle |
| J6 | Java, wrong AuthMe password (negative) | join, `/login` with wrong password, try move+chat, then correct `/login` | wrong password rejected, movement/chat blocked pre-login, correct login unblocks — proves AuthMe still guards with boost on |

Rules: run J1→J6 in order, STOP at first FAIL (later rows are
meaningless if join itself is broken); one log file per row
(`logs/J<n>.log`), grep each for `ERROR|exception|Timed out|
disabling` — any hit = FAIL even if the client "looked fine".
PLAY→CONFIGURATION reconfiguration has no vanilla trigger:
record UNVERIFIED, never inferred from disconnect/rejoin.
Any FAIL = Krypton (and Ferrite, if combined run) stays
default-off; record row, client version, and log excerpt.

4. Chunky pregen radius 500 same seed flag on/off, chunk hash
   equal (Noisium/C2ME/ScalableLux), world loads on stock Leaf.
5. Villager/trader + redstone + hopper sanity (Lithium territory
   already in Leaf; regression check only).
6. 1h soak, no OOM, RSS slope flat (AllTheLeaks gate).

Any gate fail = boost stays default-off with numbers recorded,
same rule as BENCHMARK.md. Plugin compat is never traded for a
benchmark win: a fork that breaks Geyser/Chunky/LuckPerms is
useless for the app's kids-and-friends use case.
