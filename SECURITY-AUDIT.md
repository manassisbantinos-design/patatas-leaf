# Patatas Leaf — Security Audit (2026-12-25)

Scope: prototype/, integration/, patches/, scripts/ (upstream/ excluded).
Method: grep + manual read. No publish, no push in this batch.

## Verdict
No secrets, no network listeners, no shell-out from Java, no
deserialization, no setAccessible. All boosts default OFF.
Main risks are DoS/resource-exhaustion when a boost is enabled,
not remote code execution. Nothing here should default-on without
the existing A/B + soak gates.

## Findings

### MEDIUM
1. **Dynamic heap = 100% MemAvailable** (scripts/benchmark-vm.sh,
   soak-alltheleaks.sh): `-Xmx` takes all free RAM; on a shared VM
   this can OOM-kill neighbours/host processes (self-DoS). User
   explicitly asked max-dynamic; keep for VM tests only, never as
   app default on a phone with other apps. Mitigation if reused:
   cap at available minus fixed reserve (e.g. 256MB).
   FIXED 2026-12-26: both scripts now cap dynamic heap at
   MemAvailable − margin max(512MB, 25%) (same rule ferrite-ab.sh
   already had) and refuse a real boot (exit 3) if the capped heap
   is <256MB; dry-run warns instead. benchmark-vm.sh also resolved
   `dynamic` only inside dry-run, so a real default run passed
   `-Xmxdynamic` — resolution now happens once before both paths.
2. **Unbounded deferred queue + trim hooks**
   (modernfix/ModernFixWiring.java): QUEUE and TRIM_HOOKS grow
   without cap; a buggy/malicious plugin registering in a loop
   leaks memory and runDeferred() executes arbitrary Runnables
   after Done. Add caps (e.g. 256 tasks / 64 hooks) + dedupe by name.
3. **ThreadPoolExecutor max = Integer.MAX_VALUE**
   (patches/0007-threadtweak.patch, upstream pattern kept):
   unbounded thread creation under load = thread/memory exhaustion.
   Cap max pool (e.g. cores*2) with bounded queue + rejection policy.
4. **Krypton flush hold** (krypton/KryptonFlushHandler.java):
   holds outbound packets up to queue/latency caps; if caps are
   raised by config, a slow client pins server memory. Backpressure
   rule (!isWritable -> flush) exists — keep it mandatory, cap
   flushBytes in config validation, never hold login/keepalive
   (already PLAY-only).

### LOW
5. **Reflection to android.os.Process**
   (threadtweak/AndroidThreadPriority.java): public API only
   (getMethod, no setAccessible), fixed class/method names, no
   user input. Safe; keep it that way.
6. **EXTRA_JAVA_FLAGS unquoted word-splitting**
   (benchmark-vm.sh, soak-alltheleaks.sh): intentional for flags,
   but anyone controlling the env controls JVM args (e.g.
   -javaagent). Local scripts only; document, don't run with
   untrusted env.
7. **Benchmark copies whole server dir to /tmp**
   (benchmark-vm.sh, soak): copies world/plugins/configs (may hold
   plugin tokens) into mktemp dir (0700 by default — ok) and
   rm -rf on exit. --keep leaves a full copy behind; warn in help.
   Auto-writes eula=true in the copy only.
8. **C2meDeltaScheduler creates a pool per call**: fixed pool sized
   min(workers, sections), shutdownNow in finally. If wired per
   chunk at high rate, thread churn; reuse a shared bounded pool.
   workers value must be clamped (config could set huge -> threads).
9. **ReloadCache trusts caller sizeBytes**: a caller lying about
   size defeats the byte cap. Internal callers only; validate or
   measure where feasible.
10. **FastMap MAX_STATES near Integer.MAX_VALUE**: overflow-tested
    (FastMapTest), allocation is bounded by real blockstate counts
    from registry, not player input. OK.

### INFO / positives
- All boost configs DEFAULT_ENABLED=false; Ferrite needs both
  -D flag and config true to engage (verified CI #19 boot).
  Guard hardened 2026-12-26 (check-compat-defaults.py): it only
  checked the declaration, so a later unconditional `enabled =
  true;` / `set*Enabled(true)` passed unseen (fixture-proved);
  now scans comment/string-stripped code for any force-on, and
  patch `--- a/` targets too (API-file deletion via +++ /dev/null).
- No hardcoded credentials/tokens/keys found in scope.
- No new sockets/ports; Krypton is outbound-flush only, Geyser UDP
  untouched.
- integrate-into-leaf.sh: quoted vars, fails loud on missing
  packages, copies only .java from fixed lists.
- apply-*-nms.py: anchor edits with drift exit 2 + context dump,
  idempotent markers; no eval/exec of file content.
- Licence gates already tracked per boost (LGPL/MIT) in roadmap.

## Gates before any default-on / public release
1. Caps for findings 2, 3, 4, 8 in code + tests.
2. Config validation: clamp every numeric (flushBytes, workers,
   cache MB) to sane ranges; reject, don't trust.
3. Phone soak (Kirin 710) + plugin compat + world-hash parity per
   boost, as already required.
4. Paperclip/JRE artifact checksums published with any release;
   verify mojang jar hash on first download (paperclip does).
5. Re-audit after NMS wiring lands (patches 0002-0007 applied),
   since drafts are not yet active in game.
