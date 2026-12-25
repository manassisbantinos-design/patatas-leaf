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
     pool cores/2 -> ThreadTweakConfig.workers (cores-1) and thread
     priority NORM-1 -> MIN+1 background, only when
     performance.thread-tweak.enabled (default off = stock exactly).

Fail-loud: anchor drift -> exit 2 + core-wiring-context.txt.
Idempotent via marker. Config flip = rollback. No gain claimed:
ThreadTweak est. TPS +0-5% (can hurt), AllTheLeaks 24h stability;
both gated by Kirin 710 A/B / soak before default-on.
"""
import pathlib
import sys

MARKER = "PatatasLeaf - core wiring"
ROOTS = ["leaf-server/src/main/java", "Leaf-Server/src/main/java"]

EDITS = [
    {
        "file": "org/dreeam/leaf/async/path/NodeEvaluatorCache.java",
        "anchor": "        NODE_EVALUATORS.computeIfAbsent(feature, key -> new ArrayDeque<>()).offer(nodeEvaluator);",
        "replace": (
            "        java.util.ArrayDeque<NodeEvaluator> pool = NODE_EVALUATORS.computeIfAbsent(feature, key -> new ArrayDeque<>()); // " + MARKER + "\n"
            "        if (org.dreeam.leaf.alltheleaks.LeakGuardWiring.keepPooled(pool.size(), Runtime.getRuntime().maxMemory() / 1048576L, 64L)) pool.offer(nodeEvaluator);"
        ),
    },
    {
        "file": "org/dreeam/leaf/async/ExecutorFactory.java",
        "anchor": "        return new ThreadPoolExecutor(Math.max(4, Runtime.getRuntime().availableProcessors() / 2), Integer.MAX_VALUE,",
        "replace": (
            "        return new ThreadPoolExecutor(org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled // " + MARKER + "\n"
            "            ? org.dreeam.leaf.threadtweak.ThreadTweakConfig.workers(Runtime.getRuntime().availableProcessors(), org.dreeam.leaf.config.modules.opt.ThreadTweak.workers)\n"
            "            : Math.max(4, Runtime.getRuntime().availableProcessors() / 2), Integer.MAX_VALUE,"
        ),
    },
    {
        "file": "org/dreeam/leaf/async/ExecutorFactory.java",
        "anchor": "                    ret.setPriority(Thread.NORM_PRIORITY - 1);",
        "replace": (
            "                    ret.setPriority(org.dreeam.leaf.config.modules.opt.ThreadTweak.enabled ? Thread.MIN_PRIORITY + 1 : Thread.NORM_PRIORITY - 1); // " + MARKER
        ),
    },
]


def find(leaf, rel):
    for root in ROOTS:
        p = leaf / root / rel
        if p.is_file():
            return p
    hits = [p for p in leaf.rglob(pathlib.Path(rel).name)
            if "patches" not in p.parts]
    return hits[0] if hits else None


def main(argv):
    check = "--check" in argv
    args = [a for a in argv if a != "--check"]
    if len(args) != 1:
        print("usage: apply-core-wiring.py <leaf-checkout> [--check]", file=sys.stderr)
        return 2
    leaf = pathlib.Path(args[0])
    planned = {}
    for edit in EDITS:
        path = find(leaf, edit["file"])
        if path is None:
            return dump(leaf, f"missing {edit['file']}")
        src = planned.get(path) or path.read_text(errors="replace")
        if MARKER in src and edit["anchor"] not in src:
            planned[path] = src
            continue
        if src.count(edit["anchor"]) != 1:
            return dump(leaf, f"anchor count {src.count(edit['anchor'])} in {path}: {edit['anchor'][:60]}")
        planned[path] = src.replace(edit["anchor"], edit["replace"])
    if check:
        print("core-wiring anchors OK (check only)")
        return 0
    for path, src in planned.items():
        path.write_text(src)
        print(f"core-wiring applied: {path}")
    return 0


def dump(leaf, why):
    out = leaf / "core-wiring-context.txt"
    leaf.mkdir(parents=True, exist_ok=True)
    out.write_text(f"anchor drift: {why}\n")
    print(f"FAIL: {why}; context -> {out}", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
