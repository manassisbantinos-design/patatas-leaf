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
    # Sorted: rglob order is filesystem-dependent (same as Krypton).
    hits = sorted((p for p in leaf.rglob("MinecraftServer.java")
                   if "minecraft-patches" not in p.parts), key=str)
    return hits[0] if hits else None


def dump_context(leaf, server, why, check=False):
    if check or not leaf.is_dir():
        # --check must be side-effect free; a missing leaf dir has
        # nowhere to write context (same pattern as core-wiring).
        print(f"FAIL: {why}", file=sys.stderr)
        return 2
    out = leaf / "modernfix-nms-context.txt"
    lines = [f"anchor drift: {why}", f"server: {server}"]
    if server and server.is_file():
        src = server.read_text(encoding="utf-8",
                               errors="replace").splitlines()
        for i, line in enumerate(src):
            if '"Done' in line or "reloadResources" in line:
                lo, hi = max(0, i - 5), min(len(src), i + 6)
                lines.append(f"--- line {i + 1} ---")
                lines += [f"{j + 1}: {src[j]}" for j in range(lo, hi)]
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")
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
    if not leaf.is_dir():
        return dump_context(leaf, None, f"not a directory: {leaf}", check)
    server = find_server(leaf)
    if server is None:
        return dump_context(leaf, None, "MinecraftServer.java not found",
                            check)
    try:
        # Strict UTF-8: locale-dependent read/write could silently
        # corrupt bytes instead of failing loud (as core-wiring).
        src = server.read_text(encoding="utf-8")
    except UnicodeDecodeError as exc:
        return dump_context(leaf, server,
                            f"not valid UTF-8: {server}: {exc}", check)
    if MARKER in src:
        # Marker alone is not proof: a partial edit (import without
        # hook, or vice versa) must fail loud, not report success
        # with the Done hook silently missing.
        if src.count(IMPORT) == 1 and src.count(HOOK) == 1:
            print(f"already applied: {server}")
            return 0
        return dump_context(
            leaf, server,
            f"partial/duplicate ModernFix marker "
            f"(import x{src.count(IMPORT)}, hook x{src.count(HOOK)})",
            check)
    if ("import org.dreeam.leaf.modernfix.ModernFixWiring;" in src
            or "ModernFixWiring.onServerDone()" in src):
        # Markerless pre-existing import/hook (hand edit, other patch):
        # adding ours would duplicate the import (compile error) or
        # double-fire the hook. Fail loud instead of guessing.
        return dump_context(
            leaf, server,
            "ModernFix import/hook present without PatatasLeaf marker",
            check)
    # Anchor 1: the Done log call itself, as a standalone statement
    # (vanilla: LOGGER.info("Done ({})! ...", ...);). A bare "Done
    # substring would also match an earlier shadow line (field,
    # comment, other logger/level), landing the hook in the wrong
    # place; no match -- or more than one -- fails loud instead.
    # The line must also END the statement (");" + optional comment):
    # a wrapped multi-line call would otherwise get the hook inserted
    # mid-statement, breaking compilation instead of failing loud.
    done = list(re.finditer(
        r'(?m)^([ \t]*)LOGGER\.info\([ \t]*"Done \(\{\}\)![^\n]*\);'
        r'[ \t]*(?://[^\n]*)?\n', src))
    if len(done) != 1:
        return dump_context(
            leaf, server,
            f'expected exactly 1 LOGGER.info("Done ({{}})!..." log line, '
            f'found {len(done)}', check)
    m = done[0]
    indent = m.group(1)
    src = src[:m.end()] + f"{indent}{HOOK}\n" + src[m.end():]
    # Anchor 2: last import line; insert ours after it.
    imports = list(re.finditer(r"(?m)^import [^\n]*\n", src))
    if not imports:
        return dump_context(leaf, server, "no import block", check)
    at = imports[-1].end()
    src = src[:at] + IMPORT + "\n" + src[at:]
    if check:
        print(f"check OK: anchors found in {server} (not written)")
        return 0
    server.write_text(src, encoding="utf-8")
    print(f"applied ModernFix Done hook: {server}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
