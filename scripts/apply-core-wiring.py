#!/usr/bin/env python3
"""Core Leaf wiring (half-day wave): ThreadTweak + AllTheLeaks.

Run AFTER applyAllPatches + integrate-into-leaf.sh, BEFORE paperclip:

    python3 ../scripts/apply-core-wiring.py . [--check]

Unlike Ferrite/ModernFix (generated NMS), both targets are plain Leaf
sources with stable upstream context (verified ver/26.1.2):
  1. async/path/NodeEvaluatorCache.returnNodeEvaluator: unbounded
     per-feature pool -> LeakGuardWiring.keepPooled cap
     (performance.alltheleaks, default off = stock unbounded).
  2. async/ExecutorFactory.buildFoliaAsyncSchedulerExecutor: core
     pool cores/2 -> ThreadTweakConfig.workers (cores-1) only when
     performance.thread-tweak.enabled, and thread priority
     NORM-1 -> BACKGROUND (MIN+1) only when enabled AND
     android-priorities (same gate as patches/0007; default off =
     stock exactly).
  3. Same method, diagnostic only: one info log per executor build
     with effective enabled/workers/cores/pool/priority/virtual
     values (virtual=true = pool/priority bypassed), to settle
     config-load timing from a boot log. No behaviour change.

Fail-loud: anchor drift -> exit 2 + core-wiring-context.txt.
Idempotent via PER-EDIT markers (core wiring:<id>): a file with one
edit applied and another edit's anchor drifted fails loud instead of
silently skipping. Trees wired by the old per-file marker must be
re-checked-out fresh (anchor absent + per-edit marker absent = drift).
Config flip = rollback. No gain claimed:
ThreadTweak est. TPS +0-5% (can hurt), AllTheLeaks 24h stability;
both gated by Kirin 710 A/B / soak before default-on.
"""
import pathlib
import sys

MARKER = "PatatasLeaf - core wiring"
ROOTS = ["leaf-server/src/main/java", "Leaf-Server/src/main/java"]


def marker(edit_id):
    return f"{MARKER}:{edit_id}"


KEEP = ("org.dreeam.leaf.alltheleaks.LeakGuardWiring.keepPooled"
        "(pool.size(), Runtime.getRuntime().maxMemory() / 1048576L, 64L)")

EDITS = [
    {
        # NodeEvaluatorCache shape per Leaf branch (verified raw
        # upstream 2026-12-30): 26.1.2 NODE_EVALUATORS+feature,
        # 1.21.11 nodeEvaluators+feature, 26.2/26.3 pool local var,
        # 1.21.4-1.21.8 getQueueForFeatures Queue. Exactly one
        # variant must match; zero/two = drift, never guess.
        "id": "alltheleaks-pool",
        "file": "org/dreeam/leaf/async/path/NodeEvaluatorCache.java",
        "variants": [
            ("        NODE_EVALUATORS.computeIfAbsent(feature, key -> new ArrayDeque<>()).offer(nodeEvaluator);",
             "        java.util.ArrayDeque<NodeEvaluator> pool = NODE_EVALUATORS.computeIfAbsent(feature, key -> new ArrayDeque<>()); // " + marker("alltheleaks-pool") + "\n"
             f"        if ({KEEP}) pool.offer(nodeEvaluator);"),
            ("        nodeEvaluators.computeIfAbsent(feature, key -> new ArrayDeque<>()).offer(nodeEvaluator);",
             "        java.util.ArrayDeque<NodeEvaluator> pool = nodeEvaluators.computeIfAbsent(feature, key -> new ArrayDeque<>()); // " + marker("alltheleaks-pool") + "\n"
             f"        if ({KEEP}) pool.offer(nodeEvaluator);"),
            ("        pool.offer(nodeEvaluator);",
             f"        if ({KEEP}) pool.offer(nodeEvaluator); // " + marker("alltheleaks-pool")),
            ("        getQueueForFeatures(nodeEvaluatorFeatures).offer(nodeEvaluator);",
             "        java.util.Queue<NodeEvaluator> pool = getQueueForFeatures(nodeEvaluatorFeatures); // " + marker("alltheleaks-pool") + "\n"
             f"        if ({KEEP}) pool.offer(nodeEvaluator);"),
        ],
    },
    {
        "id": "threadtweak-pool",
        "optional": True,  # no ExecutorFactory pre-1.21.11
        "file": "org/dreeam/leaf/async/ExecutorFactory.java",
        "anchor": "        return new ThreadPoolExecutor(Math.max(4, Runtime.getRuntime().availableProcessors() / 2), Integer.MAX_VALUE,",
        "replace": (
            "        return new ThreadPoolExecutor(org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled // " + marker("threadtweak-pool") + "\n"
            "            ? org.dreeam.leaf.threadtweak.ThreadTweakConfig.workers(Runtime.getRuntime().availableProcessors(), org.dreeam.leaf.config.modules.opt.ThreadTweak.workers)\n"
            "            : Math.max(4, Runtime.getRuntime().availableProcessors() / 2), Integer.MAX_VALUE,"
        ),
    },
    {
        "id": "threadtweak-priority",
        "optional": True,  # no ExecutorFactory pre-1.21.11
        "file": "org/dreeam/leaf/async/ExecutorFactory.java",
        "anchor": "                    ret.setPriority(Thread.NORM_PRIORITY - 1);",
        # Gate aligned with patches/0007: priority drop requires BOTH
        # enabled and android-priorities; enabling thread-tweak alone
        # must not silently lower thread priority.
        "replace": (
            "                    ret.setPriority(org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled && org.dreeam.leaf.config.modules.opt.ThreadTweak.androidPriorities"
            " ? org.dreeam.leaf.threadtweak.AndroidThreadPriority.javaPriority(org.dreeam.leaf.threadtweak.AndroidThreadPriority.Role.BACKGROUND)"
            " : Thread.NORM_PRIORITY - 1); // " + marker("threadtweak-priority")
        ),
    },
    {
        # Diagnostic only, no behaviour change: one info line per
        # executor build (normally once at boot) with the EFFECTIVE
        # values at build time. This settles config-load timing (pool
        # is sized once here, priority is re-read per new thread) and
        # makes the virtual-thread bypass visible: virtual=true means
        # the logged pool/priority are NOT applied. Expressions mirror
        # the pool/priority edits above; keep them in sync. Anchored
        # at method start so it also applies cleanly on a tree wired
        # by the previous 3-edit version. Default-off: stock values
        # logged, pool/priority untouched.
        "id": "threadtweak-effective-log",
        "optional": True,  # no ExecutorFactory pre-1.21.11
        "file": "org/dreeam/leaf/async/ExecutorFactory.java",
        # Anchor spans the next line too: the signature alone survives
        # in the replacement, which would break idempotent skip
        # (marker=1 and anchor=1 reads as drift).
        "anchor": "    public static ExecutorService buildFoliaAsyncSchedulerExecutor() {\n        // Leaf start - Virtual thread support for folia async scheduler",
        "replace": (
            "    public static ExecutorService buildFoliaAsyncSchedulerExecutor() { // " + marker("threadtweak-effective-log") + "\n"
            "        LoggerFactory.getLogger(\"PatatasLeaf\").info(\"ThreadTweak effective at Folia async executor build: enabled={}, androidPriorities={}, configuredWorkers={}, cores={}, poolCoreSize={}, threadPriority={}, virtualThreads={} (virtual=true bypasses pool/priority)\",\n"
            "            org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled, org.dreeam.leaf.config.modules.opt.ThreadTweak.androidPriorities, org.dreeam.leaf.config.modules.opt.ThreadTweak.workers, Runtime.getRuntime().availableProcessors(),\n"
            "            org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled ? org.dreeam.leaf.threadtweak.ThreadTweakConfig.workers(Runtime.getRuntime().availableProcessors(), org.dreeam.leaf.config.modules.opt.ThreadTweak.workers) : Math.max(4, Runtime.getRuntime().availableProcessors() / 2),\n"
            "            org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled && org.dreeam.leaf.config.modules.opt.ThreadTweak.androidPriorities ? org.dreeam.leaf.threadtweak.AndroidThreadPriority.javaPriority(org.dreeam.leaf.threadtweak.AndroidThreadPriority.Role.BACKGROUND) : Thread.NORM_PRIORITY - 1,\n"
            "            org.dreeam.leaf.config.modules.opt.VirtualThreadSupport.foliaAsyncScheduler);\n"
            "        // Leaf start - Virtual thread support for folia async scheduler"
        ),
    },
]


def find(leaf, rel):
    # Known roots only: an rglob fallback could silently pick a wrong
    # copy (build/test/backup) after a layout change instead of
    # failing loud.
    for root in ROOTS:
        p = leaf / root / rel
        if p.is_file():
            return p
    return None


def main(argv):
    check = "--check" in argv
    args = [a for a in argv if a != "--check"]
    if len(args) != 1:
        print("usage: apply-core-wiring.py <leaf-checkout> [--check]", file=sys.stderr)
        return 2
    leaf = pathlib.Path(args[0])
    if not leaf.is_dir():
        print(f"FAIL: not a directory: {leaf}", file=sys.stderr)
        return 2
    planned = {}
    changed = set()
    for edit in EDITS:
        path = find(leaf, edit["file"])
        if path is None:
            if edit.get("optional"):
                print(f"core-wiring skip {edit['id']}: "
                      f"{edit['file']} absent on this Leaf branch")
                continue
            return dump(leaf, f"missing {edit['file']}", check)
        if path in planned:
            src = planned[path]
        else:
            try:
                # Strict UTF-8: errors="replace" would silently write
                # U+FFFD back over invalid bytes instead of failing loud.
                src = path.read_text(encoding="utf-8")
            except UnicodeDecodeError as exc:
                return dump(leaf, f"not valid UTF-8: {path}: {exc}", check)
        variants = edit.get("variants") or [(edit["anchor"],
                                             edit["replace"])]
        marks = src.count(marker(edit["id"]))
        hits = [(a, r) for a, r in variants if src.count(a) == 1]
        anchors = sum(src.count(a) for a, _ in variants)
        if marks == 1 and anchors == 0:
            planned[path] = src  # this edit already applied; skip it only
            continue
        if marks != 0 or len(hits) != 1:
            # Covers partial wiring (sibling edit applied, this anchor
            # drifted), duplicate markers, and old per-file-marker
            # trees: never silently skip.
            return dump(leaf, f"edit {edit['id']}: marker count {marks}, "
                              f"anchor count {anchors} in {path}: "
                              f"{variants[0][0][:60]}", check)
        planned[path] = src.replace(hits[0][0], hits[0][1])
        changed.add(path)
    if check:
        print("core-wiring anchors OK (check only)")
        return 0
    for path in sorted(changed):
        path.write_text(planned[path], encoding="utf-8")
        print(f"core-wiring applied: {path}")
    if not changed:
        print("core-wiring already applied (all per-edit markers present)")
    return 0


def dump(leaf, why, check=False):
    if check or not leaf.is_dir():
        # --check must be side-effect free; never create directories.
        print(f"FAIL: {why}", file=sys.stderr)
        return 2
    out = leaf / "core-wiring-context.txt"
    out.write_text(f"anchor drift: {why}\n", encoding="utf-8")
    print(f"FAIL: {why}; context -> {out}", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
