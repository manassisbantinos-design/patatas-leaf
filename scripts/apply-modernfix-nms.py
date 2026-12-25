#!/usr/bin/env python3
"""Apply the ModernFix subset Done hook to GENERATED Leaf sources in CI.

Run AFTER `./gradlew applyAllPatches` (and integrate-into-leaf.sh,
which copies modernfix/ + ModernFixSubset into the tree), BEFORE
createPaperclipJar:

    python3 ../scripts/apply-modernfix-nms.py . [--check]

Why a script instead of a static patch: patches/0003 context lines
are placeholders; real context only exists in paperweight-generated
sources (same route as apply-ferrite-nms.py / Ferrite 0315). This
script anchor-edits MinecraftServer.java:
  1. adds `import org.dreeam.leaf.modernfix.ModernFixWiring;`
  2. after the "Done (" startup log line, inserts
     `org.dreeam.leaf.modernfix.ModernFixWiring.onServerDone();`
     (deferred FIFO + trim; no-op when performance.modernfix off)

Reload-trim and deferrable-task call sites are NOT in this first
iteration: they need the generated reloadResources/datapack bodies
from a context dump first (<=3 defer, <=2 cache sites, see
MODERNFIX-WIRING.md). Fail-loud: anchor drift -> exit 2 +
modernfix-nms-context.txt with the Done/reload surroundings, which
is the context-regen input for the durable feature patch
(next free number after Ferrite's 0315 = 0316, verify at regen).

Idempotent: marker "PatatasLeaf - ModernFix" short-circuits.
Default off = stock Leaf startup/reload (config flip = rollback).
LGPL-3.0-only upstream: policy reimplemented, no code copied.
"""
import pathlib
import re
import sys

MARKER = "PatatasLeaf - ModernFix"
SERVER = "net/minecraft/server/MinecraftServer.java"
CANDIDATE_ROOTS = [
    "Leaf-Server/src/main/java",
    "leaf-server/src/minecraft/java",
    "leaf-server/src/main/java",
]
IMPORT = "import org.dreeam.leaf.modernfix.ModernFixWiring; // " + MARKER
HOOK = ("org.dreeam.leaf.modernfix.ModernFixWiring.onServerDone();"
        " // " + MARKER + " subset Done hook (default off)")


def find_server(leaf: pathlib.Path):
    for root in CANDIDATE_ROOTS:
        p = leaf / root / SERVER
        if p.is_file():
            return p
    hits = [p for p in leaf.rglob("MinecraftServer.java")
            if "minecraft-patches" not in p.parts]
    return hits[0] if hits else None


def dump_context(leaf, server, why):
    out = leaf / "modernfix-nms-context.txt"
    lines = [f"anchor drift: {why}", f"server: {server}"]
    if server and server.is_file():
        src = server.read_text(errors="replace").splitlines()
        for i, line in enumerate(src):
            if '"Done' in line or "reloadResources" in line:
                lo, hi = max(0, i - 5), min(len(src), i + 6)
                lines.append(f"--- line {i + 1} ---")
                lines += [f"{j + 1}: {src[j]}" for j in range(lo, hi)]
    out.write_text("\n".join(lines) + "\n")
    print(f"FAIL: {why}; context -> {out}", file=sys.stderr)
    return 2


def main(argv):
    check = "--check" in argv
    args = [a for a in argv if a != "--check"]
    if len(args) != 1:
        print("usage: apply-modernfix-nms.py <leaf-checkout> [--check]",
              file=sys.stderr)
        return 2
    leaf = pathlib.Path(args[0])
    server = find_server(leaf)
    if server is None:
        return dump_context(leaf, None, "MinecraftServer.java not found")
    src = server.read_text()
    if MARKER in src:
        print(f"already applied: {server}")
        return 0
    # Anchor 1: Done log line (vanilla: LOGGER.info("Done ({})! ..."))
    m = re.search(r'(?m)^([ \t]*)[^\n]*"Done[^\n]*\n', src)
    if not m:
        return dump_context(leaf, server, 'no "Done log line')
    indent = m.group(1)
    src = src[:m.end()] + f"{indent}{HOOK}\n" + src[m.end():]
    # Anchor 2: last import line; insert ours after it.
    imports = list(re.finditer(r"(?m)^import [^\n]*\n", src))
    if not imports:
        return dump_context(leaf, server, "no import block")
    at = imports[-1].end()
    src = src[:at] + IMPORT + "\n" + src[at:]
    if check:
        print(f"check OK: anchors found in {server} (not written)")
        return 0
    server.write_text(src)
    print(f"applied ModernFix Done hook: {server}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
