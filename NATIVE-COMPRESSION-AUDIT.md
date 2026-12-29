# Native compression audit — libdeflate / zstd on Android aarch64

Date: 2026-12-28. Status: **audit + gate only. Nothing wired, no gain
claimed, no `.so` built or shipped.** Prototype policy:
`prototype/src/main/java/org/dreeam/leaf/krypton/NativeCompressionGate.java`
(default off, pure decision logic, unit test beside it).

## Verdict in one line

Paper/Leaf **already have** native libdeflate network compression
(Velocity natives lineage, now PaperMC `crumple`), but the shipped
aarch64 `.so` files are **Linux glibc/musl builds, not Android
bionic** — so on the phone they almost certainly fail to load and
Paper silently falls back to Java zlib. The missing piece is not a
new compressor; it is one bionic cross-compile of the existing
compress-only native, plus a load-path that Android allows. zstd is
**not** usable for network traffic at all (wire format is zlib), and
for region files vanilla already offers `lz4`, which must be A/B'd
before inventing a custom zstd region format.

## What already exists (verified from upstream sources)

- Paper has used Velocity's native compression/encryption since
  2021; in Dec 2026 Paper PR #14585 switched that to the standalone
  PaperMC `crumple` library (same codecs, "functionality is a
  no-op"). Leaf inherits this from Paper. Compression = libdeflate
  (zlib wire-compatible); encryption = OpenSSL on Linux.
  Sources: https://github.com/PaperMC/Paper/pull/14585 ,
  https://github.com/PaperMC/crumple
- crumple/Velocity natives are published for Linux x86_64, Linux
  aarch64 (glibc + musl variants) and macOS aarch64. **No Android /
  bionic variant is listed.** A glibc-linked `.so` does not load
  under bionic (different libc, symbol versioning); musl builds do
  not load either. Expected phone behaviour today: native load
  fails, Java `java.util.zip` fallback runs, server works.
  **To confirm on device (next step, not yet done):** grep the Leaf
  boot log on the Honor 8X for the Paper natives line
  (`Using ... compression from crumple` / velocity-native variant
  wording depends on Leaf's Paper base) and record which variant
  was selected. Until that log is captured, "fallback on phone" is
  a strong inference, not a measurement.
- Region/world compression is a separate path: vanilla
  `region-file-compression` in `server.properties` accepts
  `deflate` (default), `lz4`, `none` (and Paper 26.1 merged its old
  `compression-format` into this key, adding `gzip`). LZ4 = less
  CPU, bigger files; changing it does not recompress existing
  chunks. Source: https://www.minecraft.net/en-us/article/minecraft-snapshot-24w04a

## Network vs world: where each idea can even apply

| Path | Wire/disk format | libdeflate | zstd |
|---|---|---|---|
| Network packets | zlib (protocol-fixed) | Yes — drop-in, this is what crumple does | **No** — clients expect zlib; not negotiable |
| Region files | type byte: 1 gzip, 2 zlib, 3 none, 4 LZ4, 127 custom | Yes for type 2 (same bytes format, faster codec) but region code uses `java.util.zip` streams — separate wiring from network | Only as custom type 127: world becomes unreadable by vanilla/other servers/tools until converted back. Corruption/portability risk, not a default |

So "zstd aarch64" as a network idea is dead on protocol grounds,
and as a region idea it competes with the already-shipped vanilla
`lz4` option, which needs zero native code. Order of experiments
on the phone: (1) confirm current native/fallback state from log,
(2) A/B `region-file-compression=lz4` vs `deflate` on a world copy
(chunk load/save CPU vs world size), (3) only then consider
building bionic libdeflate.

## What a bionic build would take (cost side)

1. Cross-compile crumple's **compress-only** JNI + libdeflate with
   the Android NDK clang, target `aarch64-linux-android`, API level
   matching Patatas Java (24), `-march=armv8-a` baseline (Kirin 710
   is ARMv8.0; see patatas-java `docs/LSE-ARMV82-AUDIT.md`). Skip
   the OpenSSL cipher native entirely: online-mode encryption
   stays on the Java cipher fallback; do not drag OpenSSL/BoringSSL
   ABI problems into v1.
2. Licence check before bundling: crumple is GPL-3.0-or-later,
   libdeflate is MIT-style. Leaf/Paper already redistribute the
   glibc builds, so this is the same licence family — but the
   repo still has no root LICENSE/NOTICE (README blocker), so
   nothing ships until that is settled anyway.
3. Android load path is the real risk, not compilation: natives
   extracted to a temp dir and `dlopen`ed can hit W^X / noexec
   restrictions depending on targetSdk and where the app extracts
   them. The `.so` likely has to live in the APK `jniLibs` (or the
   app's nativeLibraryDir) and be loaded by absolute path, which
   means app-side packaging work, not just a Leaf patch. This must
   be proven with a 10-line JNI smoke `.so` on the Honor 8X before
   any crumple fork work.
4. Maintenance: every crumple/Paper bump re-checks the JNI surface.
   Prefer upstreaming an Android variant or tracking crumple's
   build scripts over a private fork of the C code.

## Expected benefit (honest bounds, unmeasured)

Network compression CPU only matters with players sending/receiving
many large packets (chunk sends on join/explore). Idle = 0. With
1–4 players on a phone the compressor is unlikely to be the top
MSPT cost vs tick/chunk work; treat any TPS gain as unproven until
the A/B below. Region deflate via libdeflate would speed chunk
save/load compression, but `lz4` may already capture most of that
CPU saving at a disk-size cost — measure that first, it is free.

## Gate (all must pass before wiring)

- [ ] Boot log captured on Honor 8X showing current
      compression variant (native vs Java fallback).
- [ ] `region-file-compression=lz4` A/B on a world copy: chunk
      load/save time, MSPT p95, world size delta. If lz4 already
      removes the compression bottleneck, stop here.
- [ ] JNI smoke `.so` (NDK, armv8-a, API 24) loads from the app's
      real install layout on the Honor 8X and round-trips a zlib
      buffer byte-identical to `java.util.zip`.
- [ ] Bionic crumple-compress build in CI (artifact only), loaded
      behind `performance.krypton.native-compression=false`
      default; load failure = silent Java fallback, never boot
      failure (gate logic in `NativeCompressionGate`). Wiring
      must call `mayAttemptLoad(...)` **before** `System.load` /
      self-test and `decide(..., selfTestPassed)` only after:
      an ARMv8.2/LSE `.so` on Kirin 710 (ARMv8.0) can dlopen and
      then SIGILL inside the self-test — uncatchable, no
      fallback — so march/API/libc are pre-load checks, never
      inferred from a self-test that already executed the `.so`.
- [ ] A/B on device, 1–4 players or bot join/explore load:
      network-thread CPU + MSPT p95, flag off/on, same world copy.
      Keep only if ≥5% network CPU or ≥2% MSPT win (same bar as
      Krypton flush in `KRYPTON-NETTY-WIRING.md`); else drop.
- [ ] Join smoke: Java client + Geyser/Bedrock, online and offline
      mode, 10 min idle keepalive.

## Prototype in this repo

`NativeCompressionGate` is pure policy, two-phase (2026-12-28
23:23 batch): `mayAttemptLoad(...)` before any load/self-test,
then `decide(..., selfTestPassed)` after. Default off; native
only when explicitly enabled AND arch is aarch64 AND the `.so`
variant matches the libc (bionic build on Android, never a
glibc/musl `.so`) AND (bionic) device API is known and ≥ the
`.so` minimum API AND the `.so` march baseline is known and
runnable on the CPU (ARMv8.0 baseline on any aarch64; ARMv8.2/LSE
only on a CPU known ARMv8.2 — never attempted on Kirin 710) AND
a load self-test passed; every other case = Java fallback, and a
claimed self-test pass cannot override a march/API/libc mismatch
(`decide` re-checks `mayAttemptLoad`). The previous single-phase
`decide` required the self-test result before approving, i.e.
the `.so` had to be executed before the gate spoke — safe for a
wrong-libc `.so` (catchable load error), unsafe for LSE-on-v8.0
(SIGILL). It has no caller in the server yet (grep-verified
2026-12-28: only its unit test) — it exists so the future wiring
cannot accidentally try to load a glibc `.so` under bionic, an
LSE `.so` on Kirin 710, or boot-fail on a missing native. Flush
side audited same batch, no change: `KryptonConfig.DEFAULT_ENABLED
= false`, handler installed only when enabled + PLAY-only
(`KryptonFlushHandler`), rollback via live `syncConfig()`,
close/disconnect/removal/inactive all drain held bytes.
