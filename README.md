# Patatas Leaf — FerriteCore-into-Leaf prototype scaffold

Goal: port FerriteCore's **server-side** RAM optimisations (FastMap
blockstate neighbours first) into a Leaf fork, so PatatasMC's Leaf
engine gets Ferrite-style RAM savings without Fabric.

**Status: scaffold only. No working fork, no build verified.**
Upstream checkouts under `upstream/` (Leaf `ver/26.1.2`,
FerriteCore `26.1`, shallow clones, 2026-12-25) are reference
reading only. Nothing here is published; no jar is bundled into the
PatatasMC app, and FerriteCore is **not** faked on Leaf.

Full assessment (what to port, expected gain, risks, time):
`~/workspace/patatasmc-app/docs/FERRITE-LEAF.md`. Plan: `PLAN.md`.

## Build requirements (when prototype work starts)

- JDK 25 (Leaf 26.1.2), Gradle via the Leaf wrapper, network access
  for Mojang/Paper dependencies, several GB disk.
- paperweight flow: apply patches, build paperclip jar, boot test
  world, A/B idle RSS + TPS with the flag on/off.
- This VM has JDK 17 only, so the fork cannot be built here yet.

## Batch update 2026-12-25 (boost priority)
- FastMap implemented: `prototype/src/main/java/org/dreeam/leaf/ferrite/FastMap.java`
  + `FerriteConfig.java` (flag `performance.ferrite-fastmap`, default off).
- Unit test: `prototype/src/test/java/org/dreeam/leaf/ferrite/FastMapTest.java`
  (plain main, no JUnit). Index math mirror-checked in Python; Java not
  compiled here (no JDK in VM).
- Patch draft: `patches/0001-ferrite-fastmap.patch.draft` (StateHolder/
  StateDefinition integration, regenerate context after applyPatches).
- CI: `.github/workflows/build.yml` dispatch-only: FastMap unit test +
  Leaf JDK25 applyPatches/createPaperclipJar, artifact only, no publish.
- Next approval needed: Manassis approves creating GitHub repo(s) +
  pushing patatas-leaf / patatas-java, then run workflows manually.
  Nothing pushed/published yet.
