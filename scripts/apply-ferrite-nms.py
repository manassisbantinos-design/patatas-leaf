#!/usr/bin/env python3
"""Apply the Ferrite FastMap NMS hook to GENERATED Leaf sources in CI.

Run AFTER `./gradlew applyAllPatches` (and integrate-into-leaf.sh),
BEFORE createPaperclipJar:

    python3 ../scripts/apply-ferrite-nms.py . [--check]

Why a script instead of a static patch: patches/0001 context lines are
placeholders; the real context only exists in paperweight-generated
sources. This script anchor-edits those sources, so CI either
  (a) applies cleanly and builds a paperclip with the hook inside, or
  (b) fails loud and writes ferrite-nms-context.txt with the exact
      generated method bodies, which is the context-regen input for
      turning this into leaf-server/minecraft-patches/features/
      0315-Ferrite-FastMap.patch (next free number after 0314):
      commit the edit inside Leaf-Server, ./gradlew rebuildPatches,
      upload/commit the generated 0315 patch. See FERRITE-NMS-CI.md.

Idempotent: marker "PatatasLeaf - Ferrite FastMap" short-circuits.
Flag-gated at runtime: construction only when
-Dpatatas.ferrite-fastmap=true (FastMapHooks.constructionEnabled);
default off = vanilla neighbours, patatasFastMap stays null.
"""
import pathlib
import re
import sys

MARKER = "PatatasLeaf - Ferrite FastMap"
STATE = "net/minecraft/world/level/block/state"
CANDIDATE_ROOTS = [
    "Leaf-Server/src/main/java",
    "leaf-server/src/minecraft/java",
    "leaf-server/src/main/java",
]


def find_sources(leaf: pathlib.Path):
    for root in CANDIDATE_ROOTS:
        holder = leaf / root / STATE / "StateHolder.java"
        definition = leaf / root / STATE / "StateDefinition.java"
        if holder.is_file() and definition.is_file():
            return holder, definition
    # Fallback: any generated copy, never the patch files themselves.
    holders = [p for p in leaf.rglob("StateHolder.java")
               if "minecraft-patches" not in p.parts]
    for holder in holders:
        definition = holder.with_name("StateDefinition.java")
        if definition.is_file():
            return holder, definition
    return None, None


def method_span(src: str, name: str):
    """(start, end) char span of the method body braces, or None.

    Matches the DECLARATION (modifiers + return type at line start),
    not call sites, which may appear earlier in the file.
    """
    m = re.search(
        r"(?m)^[ \t]*(?:private|protected|public|static|final|abstract|\s)+"
        r"[\w<>\[\], ?.]+?\b" + re.escape(name) + r"\s*\(", src)
    if not m:
        m = re.search(r"(?m)^[ \t]*[\w<>\[\], ?.]+?\b" + re.escape(name) + r"\s*\(", src)
    if not m:
        return None
    brace = src.find("{", m.end())
    if brace < 0:
        return None
    depth = 0
    for i in range(brace, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return brace, i + 1
    return None


class Drift(Exception):
    pass


def sub_once(src, pattern, repl, what, flags=0):
    out, n = re.subn(pattern, repl, src, count=1, flags=flags)
    if n != 1:
        raise Drift(f"anchor not found exactly once: {what} /{pattern}/")
    return out


def verify_applied(src: str, fragments, what: str) -> None:
    """Marker present != fully applied.

    A partially edited generated source (interrupted write, stale CI
    cache, or an older script version whose marker this version also
    recognises) would otherwise short-circuit as "idempotent" and
    ship a jar with half the hook: e.g. neighbours skipped/cleared
    but no FastMap branch in setValueInternal -> NPE in game, or
    StateDefinition wired but StateHolder fields missing -> compile
    error far from the cause. Fail loud (Drift -> context dump)
    instead of silently succeeding.
    """
    missing = [f for f in fragments if f not in src]
    if missing:
        raise Drift(
            f"{what}: marker present but hook incomplete, missing "
            f"{missing}; restore generated sources (applyAllPatches) "
            f"and rerun")


def edit_holder(src: str) -> str:
    if MARKER in src:
        verify_applied(src, [
            "public org.dreeam.leaf.ferrite.FastMap<S> patatasFastMap;",
            "public int patatasIndex = -1;",
            "return this.propertyKeys;",
            # Body, not just the method name: an emptied clear leaves
            # the neighbour table retained (the RAM this hook saves).
            "this.neighbors = null;",
            # Null-check, not just the lookup: unconditional FastMap
            # branch NPEs flag-off / singleton (patatasFastMap null).
            "if (this.patatasFastMap != null) {",
            "this.patatasFastMap.neighbour(this.patatasIndex, "
            "propertyIndex, valueIndex)",
            "FastMapHooks.constructionEnabled()",
            "&& !this.isSingletonState()) {",
        ], "StateHolder")
        return src
    # 1. Fields + package-private accessors after the owner field.
    #    propertyKeys is private (FerriteCore needs an @Accessor mixin),
    #    so StateDefinition (same package) uses patatasPropertyKeys().
    src = sub_once(
        src, r"(?m)^(\s*protected final O owner;\n)",
        r"""\1
    // PatatasLeaf - Ferrite FastMap: shared per-block map + own index.
    // null/-1 = vanilla neighbours (flag off / singleton).
    public org.dreeam.leaf.ferrite.FastMap<S> patatasFastMap;
    public int patatasIndex = -1;

    net.minecraft.world.level.block.state.properties.Property<?>[] patatasPropertyKeys() {
        return this.propertyKeys;
    }

    void patatasClearNeighbors() {
        this.neighbors = null;
    }
    // PatatasLeaf end
""", "StateHolder owner field")
    # 2. Neighbour lookup: FastMap when wired, vanilla otherwise.
    src = sub_once(
        src, r"return this\.neighbors\[propertyIndex\]\[valueIndex\];",
        """// PatatasLeaf - Ferrite FastMap
            if (this.patatasFastMap != null) {
                return this.patatasFastMap.neighbour(this.patatasIndex, propertyIndex, valueIndex);
            }
            return this.neighbors[propertyIndex][valueIndex];
            // PatatasLeaf end""",
        "setValueInternal neighbours return")
    # 3. Skip neighbour-table retention when FastMap will be wired by
    #    StateDefinition (that skip is the RAM saving). Singleton and
    #    flag-off keep vanilla behaviour exactly.
    span = method_span(src, "initializeNeighbors")
    if not span:
        raise Drift("initializeNeighbors method not found")
    brace = span[0]
    inject = """
        // PatatasLeaf - Ferrite FastMap: skip neighbour table retention
        if (org.dreeam.leaf.ferrite.FastMapHooks.constructionEnabled()
                && !this.isSingletonState()) {
            return;
        }
        // PatatasLeaf end"""
    return src[:brace + 1] + inject + src[brace + 1:]


HELPER = """
    // PatatasLeaf - Ferrite FastMap
    // Called with the finished state collection from
    // createMultiPropertyStates / createSinglePropertyStates
    // (FerriteCore 26.1 mixin points). propertyKeys order =
    // propertyIndex order in StateHolder.setValueInternal; the
    // FastMap builder rejects duplicate/missing slots at boot, so a
    // wrong order/index mapping fails loud, never silently in game.
    private static <O, S extends StateHolder<O, S>> void patatasInitFastMap(
            java.util.Collection<S> states) {
        if (!org.dreeam.leaf.ferrite.FastMapHooks.constructionEnabled()
                || states.isEmpty()) {
            return; // vanilla neighbours already populated
        }
        S some = states.iterator().next();
        net.minecraft.world.level.block.state.properties.Property<?>[] keys =
            some.patatasPropertyKeys();
        if (keys.length == 0) {
            return; // singleton: vanilla neighbours, never looked up
        }
        int[] sizes = new int[keys.length];
        for (int p = 0; p < keys.length; p++) {
            sizes[p] = keys[p].getPossibleValues().size();
        }
        org.dreeam.leaf.ferrite.FastMapHooks.initialize(states, sizes,
            (state, p) -> patatasValueIndex(state, keys[p]),
            (state, map, index) -> {
                state.patatasFastMap = map;
                state.patatasIndex = index;
                state.patatasClearNeighbors();
            });
    }

    @SuppressWarnings("unchecked")
    private static <O, S extends StateHolder<O, S>, T extends Comparable<T>>
    int patatasValueIndex(
            S state,
            net.minecraft.world.level.block.state.properties.Property<?> property) {
        net.minecraft.world.level.block.state.properties.Property<T> prop =
            (net.minecraft.world.level.block.state.properties.Property<T>) property;
        return prop.getInternalIndex(state.getValue(prop));
    }
    // PatatasLeaf end
"""


def hook_return(src, method, return_pattern, what):
    """Insert patatasInitFastMap(...) before a return inside `method`.

    The return expression is captured and re-emitted via a temp so the
    exact vanilla expression (states.values() copy / builder.build())
    is preserved whatever its precise shape.
    """
    span = method_span(src, method)
    if not span:
        raise Drift(f"{method} method not found")
    body = src[span[0]:span[1]]
    m = re.search(return_pattern, body)
    if not m:
        raise Drift(f"{what}: return anchor not found in {method}")
    indent = m.group(1)
    expr = m.group(2)
    replacement = (
        f"{indent}// PatatasLeaf - Ferrite FastMap\n"
        f"{indent}var patatasStates = {expr};\n"
        f"{indent}patatasInitFastMap(patatasStates);\n"
        f"{indent}return patatasStates;\n"
        f"{indent}// PatatasLeaf end"
    )
    body = body[:m.start()] + replacement + body[m.end():]
    return src[:span[0]] + body + src[span[1]:]


def edit_definition(src: str) -> str:
    if MARKER in src:
        verify_applied(src, [
            "void patatasInitFastMap(",
            "int patatasValueIndex(",
            "org.dreeam.leaf.ferrite.FastMapHooks.constructionEnabled()",
            "if (keys.length == 0) {",
            "org.dreeam.leaf.ferrite.FastMapHooks.initialize(states, sizes,",
            # Setter body: neighbours are skipped/cleared, so a
            # stripped assignment = null FastMap -> NPE on with().
            "state.patatasFastMap = map;",
            "state.patatasIndex = index;",
            "state.patatasClearNeighbors();",
        ], "StateDefinition")
        # Both creation paths must call the helper; one missing call
        # = that path's states keep skipped neighbours + null FastMap.
        if src.count("patatasInitFastMap(patatasStates);") != 2:
            raise Drift(
                "StateDefinition: marker present but expected 2 "
                "patatasInitFastMap(patatasStates); calls (multi + "
                f"single), found "
                f"{src.count('patatasInitFastMap(patatasStates);')}; "
                "restore generated sources (applyAllPatches) and rerun")
        return src
    # Multi-property: return ImmutableList.copyOf(states.values());
    src = hook_return(
        src, "createMultiPropertyStates",
        r"(?m)^([ \t]*)return (ImmutableList\.copyOf\(states\.values\(\)\));",
        "multi-property states return")
    # Single-property: return builder.build();
    src = hook_return(
        src, "createSinglePropertyStates",
        r"(?m)^([ \t]*)return (builder\.build\(\));",
        "single-property states return")
    # Helper before the class's final closing brace.
    idx = src.rstrip().rfind("}")
    if idx < 0:
        raise Drift("StateDefinition closing brace not found")
    return src[:idx] + HELPER + src[idx:]


def dump_context(holder, definition, leaf):
    out = leaf / "ferrite-nms-context.txt"
    lines = ["Ferrite NMS anchor drift — exact generated context below.",
             "Use this to fix scripts/apply-ferrite-nms.py anchors or to",
             "hand-write 0315-Ferrite-FastMap.patch. See FERRITE-NMS-CI.md.", ""]
    for path, methods in [
            (holder, ["setValueInternal", "initializeNeighbors"]),
            (definition, ["createMultiPropertyStates",
                          "createSinglePropertyStates"])]:
        lines.append(f"===== {path} =====")
        if path and path.is_file():
            src = path.read_text()
            for line in src.splitlines():
                if re.search(r"owner;|propertyKeys|neighbors|isSingletonState", line):
                    lines.append(line)
            for name in methods:
                span = method_span(src, name)
                lines.append(f"--- {name} ---")
                lines.append(src[span[0]:span[1]] if span else "NOT FOUND")
        else:
            lines.append("FILE NOT FOUND")
        lines.append("")
    out.write_text("\n".join(lines))
    return out


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    check = "--check" in argv
    leaf = pathlib.Path(args[0] if args else ".").resolve()
    holder, definition = find_sources(leaf)
    if not holder:
        ctx = dump_context(None, None, leaf)
        print(f"generated StateHolder/StateDefinition not found under {leaf}; "
              f"context: {ctx}", file=sys.stderr)
        return 2
    print(f"StateHolder:     {holder}")
    print(f"StateDefinition: {definition}")
    try:
        new_holder = edit_holder(holder.read_text())
        new_definition = edit_definition(definition.read_text())
    except Drift as e:
        ctx = dump_context(holder, definition, leaf)
        print(f"ANCHOR DRIFT: {e}\ncontext dumped: {ctx}", file=sys.stderr)
        return 2
    already = (MARKER in holder.read_text()
               and MARKER in definition.read_text())
    if check:
        print("check OK: anchors match" + (" (already applied)" if already else ""))
        return 0
    holder.write_text(new_holder)
    definition.write_text(new_definition)
    print("Ferrite NMS hook " + ("already applied (idempotent)" if already
                                 else "applied to generated sources"))
    print("Next: createPaperclipJar; boot with -Dpatatas.ferrite-fastmap=true "
          "for flag-on A/B (BENCHMARK.md). Durable patch: commit inside "
          "Leaf-Server + ./gradlew rebuildPatches -> 0315 patch.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
