#!/usr/bin/env python3
"""Fixture test for apply-ferrite-nms.py partial-apply guard.

Vanilla-shaped mock StateHolder/StateDefinition in a temp tree; no
boot, no generated NMS. Run: python3 scripts/test_apply_ferrite_nms.py
Cases: apply, idempotent re-apply, --check writes nothing, marker
present but neighbour branch stripped -> exit 2 (was silent rc 0),
marker present but one patatasInitFastMap call stripped -> exit 2,
both calls in multi (single unwired) -> exit 2, gate-negation flips,
return/fallback/skip-return/sizes/valueIndex drift -> exit 2,
extra unconditional / if(true) early return making hook fragments
unreachable -> exit 2; legit conditional guard still passes.
Creation-path temp/return drift (empty collection assigned to
patatasStates, or return null after init) -> exit 2.
Helper-scoping drift (setter lambda emptied with assignments moved
to a dead method; construction gate moved after initialize;
gate block emptied with return fragment on a later condition) -> exit 2.
Holder accessor bodies moved to dead methods -> exit 2.
Helper keys assignment unbound from patatasPropertyKeys() -> exit 2.
"""
import pathlib
import subprocess
import sys
import tempfile

SCRIPT = pathlib.Path(__file__).with_name("apply-ferrite-nms.py")
STATE = "Leaf-Server/src/main/java/net/minecraft/world/level/block/state"

HOLDER = """package net.minecraft.world.level.block.state;
public class StateHolder<O, S extends StateHolder<O, S>> {
    protected final O owner;
    private S[][] neighbors;
    private <T extends Comparable<T>, V extends T> S setValueInternal(
            Object property, int propertyIndex, V value) {
        int valueIndex = 0;
        return this.neighbors[propertyIndex][valueIndex];
    }
    void initializeNeighbors(S[][] neighbors) {
        this.neighbors = neighbors;
    }
    public boolean isSingletonState() { return false; }
}
"""

DEFINITION = """package net.minecraft.world.level.block.state;
public class StateDefinition<O, S extends StateHolder<O, S>> {
    private static <O, S extends StateHolder<O, S>> Object
    createMultiPropertyStates(Object owner, Object factory, Object props) {
        Object states = null;
        return ImmutableList.copyOf(states.values());
    }
    private static <O, S extends StateHolder<O, S>, T extends Comparable<T>>
    Object createSinglePropertyStates(Object owner, Object factory, Object p) {
        Object builder = null;
        return builder.build();
    }
}
"""


def run(root, *extra):
    return subprocess.run(
        [sys.executable, str(SCRIPT), str(root), *extra],
        capture_output=True, text=True)


def main():
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        holder, definition = state / "StateHolder.java", state / "StateDefinition.java"
        holder.write_text(HOLDER)
        definition.write_text(DEFINITION)

        r = run(root, "--check")
        assert r.returncode == 0, r.stderr
        assert holder.read_text() == HOLDER, "--check must not write"

        r = run(root)
        assert r.returncode == 0, r.stderr
        good_holder, good_def = holder.read_text(), definition.read_text()
        assert good_def.count("patatasInitFastMap(patatasStates);") == 2

        r = run(root)  # idempotent
        assert r.returncode == 0 and "already applied" in r.stdout, r.stdout + r.stderr
        assert holder.read_text() == good_holder
        assert definition.read_text() == good_def

        # Partial apply: marker + fields survive, lookup branch gone.
        broken = good_holder.replace(
            "return this.patatasFastMap.neighbour(this.patatasIndex, "
            "propertyIndex, valueIndex);", "return null;")
        assert broken != good_holder
        holder.write_text(broken)
        r = run(root)
        assert r.returncode == 2, f"partial holder must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        assert (root / "ferrite-nms-context.txt").is_file()
        holder.write_text(good_holder)

        # Partial apply: only one of two creation paths wired.
        broken = good_def.replace(
            "patatasInitFastMap(patatasStates);", "", 1)
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, f"partial definition must fail loud: {r.stdout}"
        assert "expected 1" in r.stderr, r.stderr
        assert "createMultiPropertyStates" in r.stderr, r.stderr
        definition.write_text(good_def)

        # Both calls duplicated in multi, single unwired: file-wide
        # count is still 2 and multi still logs 'engaged', so only
        # the per-method scope check catches this half-wiring.
        i1 = good_def.find("patatasInitFastMap(patatasStates);")
        i2 = good_def.find("patatasInitFastMap(patatasStates);", i1 + 1)
        broken = good_def[:i2] + good_def[i2:].replace(
            "patatasInitFastMap(patatasStates);", "", 1)
        broken = broken.replace(
            "patatasInitFastMap(patatasStates);",
            "patatasInitFastMap(patatasStates);\n"
            "        patatasInitFastMap(patatasStates);", 1)
        assert broken.count("patatasInitFastMap(patatasStates);") == 2
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, f"both-in-multi must fail loud: {r.stdout}"
        assert "createMultiPropertyStates, found 2" in r.stderr, r.stderr
        definition.write_text(good_def)

        # Partial apply: load-bearing lines stripped but marker and
        # method names survive (setter assignments, null-check, clear
        # body, index declaration). Each must fail loud, not ship a
        # half hook: neighbours skipped/cleared + null FastMap = NPE.
        for path, good, strip in [
                (definition, good_def, "state.patatasFastMap = map;"),
                (definition, good_def, "state.patatasIndex = index;"),
                (holder, good_holder,
                 "if (this.patatasFastMap != null) {"),
                (holder, good_holder, "this.neighbors = null;"),
                (holder, good_holder, "public int patatasIndex = -1;")]:
            broken = good.replace(strip, "", 1)
            assert broken != good, strip
            path.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"stripped {strip!r} must fail loud: {r.stdout}"
            assert "hook incomplete" in r.stderr, r.stderr
            path.write_text(good)

        # Semantic drift with every name/fragment class surviving:
        # gate negation flips (helper '!' removed = FastMap wired
        # flag-OFF, silently invalid A/B; holder '!' added =
        # neighbours skipped flag-OFF), return stripped off the
        # lookup, vanilla fallback replaced, skip-block return
        # stripped, sizes/valueIndex bodies gutted. Each was a
        # silent rc 0 before the scoped/exact verify.
        for path, good, old, new in [
                (definition, good_def,
                 "if (!org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()",
                 "if (org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()"),
                (holder, good_holder,
                 "if (org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()",
                 "if (!org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()"),
                (holder, good_holder,
                 "return this.patatasFastMap.neighbour",
                 "this.patatasFastMap.neighbour"),
                (holder, good_holder,
                 "return this.neighbors[propertyIndex][valueIndex];",
                 "return null;"),
                (holder, good_holder,
                 "&& !this.isSingletonState()) {\n            return;",
                 "&& !this.isSingletonState()) {"),
                (definition, good_def,
                 "sizes[p] = keys[p].getPossibleValues().size();", ""),
                (definition, good_def,
                 "return prop.getInternalIndex(state.getValue(prop));",
                 "return 0;"),
                # Helper early returns stripped: gate block emptied =
                # FastMap wired flag-OFF (silent invalid A/B, same
                # class as gate-negation); keys block emptied =
                # singleton wired/cleared instead of vanilla.
                (definition, good_def,
                 "|| states.isEmpty()) {\n            return;",
                 "|| states.isEmpty()) {"),
                (definition, good_def,
                 "if (keys.length == 0) {\n            return;",
                 "if (keys.length == 0) {")]:
            broken = good.replace(old, new, 1)
            assert broken != good, old
            path.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"drift {old!r} must fail loud: {r.stdout}"
            assert "hook incomplete" in r.stderr, r.stderr
            path.write_text(good)

        # Commented-out hook: every fragment survives verbatim as
        # comment text, so substring verify passed while the code
        # does nothing (lookup falls through to cleared neighbours;
        # setter never assigns = null FastMap). Verify must run on
        # comment-stripped code, not raw text.
        for path, good, old, new in [
                (holder, good_holder,
                 "return this.patatasFastMap.neighbour(this.patatasIndex, "
                 "propertyIndex, valueIndex);",
                 "// return this.patatasFastMap.neighbour(this.patatasIndex, "
                 "propertyIndex, valueIndex);"),
                (definition, good_def,
                 "state.patatasFastMap = map;",
                 "/* state.patatasFastMap = map; */")]:
            broken = good.replace(old, new, 1)
            assert broken != good, old
            path.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"commented-out {old!r} must fail loud: {r.stdout}"
            assert "hook incomplete" in r.stderr, r.stderr
            path.write_text(good)

        # Extra early return: every hook fragment stays present as
        # live (uncommented) code, but an unconditional return
        # before it makes it unreachable -- lookup never runs,
        # neighbours never populated flag-off, helper call /
        # initialize never reached. Substring + per-method count
        # verify passed this as idempotent rc 0. Unconditional
        # return followed by code in the same block is also a
        # Java compile error, so flagging it cannot false-positive
        # on compilable generated code. if(true) return compiles
        # (JLS conditional) and silently kills the hook; no legit
        # generated code contains it in a hooked method.
        for path, good, old, new in [
                (holder, good_holder,
                 "if (this.patatasFastMap != null) {",
                 "return null;\n            if (this.patatasFastMap != null) {"),
                (holder, good_holder,
                 "if (org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()",
                 "return;\n        if (org.dreeam.leaf.ferrite"
                 ".FastMapHooks.constructionEnabled()"),
                (holder, good_holder,
                 "if (org.dreeam.leaf.ferrite.FastMapHooks"
                 ".constructionEnabled()",
                 "if (true) return;\n        if (org.dreeam.leaf"
                 ".ferrite.FastMapHooks.constructionEnabled()"),
                (definition, good_def,
                 "patatasInitFastMap(patatasStates);",
                 "return patatasStates;\n        "
                 "patatasInitFastMap(patatasStates);"),
                (definition, good_def,
                 "org.dreeam.leaf.ferrite.FastMapHooks"
                 ".initialize(states, sizes,",
                 "return;\n        org.dreeam.leaf.ferrite"
                 ".FastMapHooks.initialize(states, sizes,")]:
            broken = good.replace(old, new, 1)
            assert broken != good, old
            path.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"early return before {old!r} must fail loud: {r.stdout}"
            assert "unreachable" in r.stderr, r.stderr
            path.write_text(good)

        # Creation-path temp/return drift: helper call count and
        # every hook fragment survive, but the temp no longer holds
        # the vanilla states (empty collection: init is a no-op and
        # the caller gets no states) or the method returns null
        # after init (engaged logs, caller NPEs). File-wide
        # presence cannot catch this: 'return patatasStates;'
        # still exists once in the other creation path. Only a
        # per-method scoped check of assignment + return can.
        for old, new in [
                ("var patatasStates = ImmutableList.copyOf"
                 "(states.values());",
                 "var patatasStates = ImmutableList.of();"),
                ("var patatasStates = builder.build();",
                 "var patatasStates = ImmutableList.of();"),
                ("return patatasStates;", "return null;")]:
            broken = good_def.replace(old, new, 1)
            assert broken != good_def, old
            definition.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"creation drift {old!r} must fail loud: {r.stdout}"
            assert "hook incomplete" in r.stderr, r.stderr
            definition.write_text(good_def)

        # Helper-scoping drift: every fragment survives file-wide,
        # but (a) the setter lambda passed to initialize is emptied
        # and its assignments moved to a dead method -- initialize
        # still logs 'engaged', neighbours stay skipped, and
        # patatasFastMap stays null (NPE on first with()); or
        # (b) the construction gate is moved after the initialize
        # call -- FastMapHooks.initialize does not gate itself
        # (only noteEngagement does), so flag-OFF boots wire
        # FastMap silently and the A/B is invalid. Only a
        # patatasInitFastMap-scoped check + gate-before-initialize
        # order check can catch these.
        setter = ("(state, map, index) -> {\n"
                  "                state.patatasFastMap = map;\n"
                  "                state.patatasIndex = index;\n"
                  "                state.patatasClearNeighbors();\n"
                  "            }")
        assert setter in good_def
        broken = good_def.replace(
            setter, "(state, map, index) -> {}", 1)
        broken = broken.replace(
            "    // PatatasLeaf end\n}",
            "    private static <O, S extends StateHolder<O, S>> void "
            "patatasDeadSetter(S state,\n"
            "            org.dreeam.leaf.ferrite.FastMap<S> map, "
            "int index) {\n"
            "        state.patatasFastMap = map;\n"
            "        state.patatasIndex = index;\n"
            "        state.patatasClearNeighbors();\n"
            "    }\n"
            "    // PatatasLeaf end\n}", 1)
        assert broken != good_def
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"dead-setter drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        definition.write_text(good_def)

        gate = ("        if (!org.dreeam.leaf.ferrite.FastMapHooks"
                ".constructionEnabled()\n"
                "                || states.isEmpty()) {\n"
                "            return; // vanilla neighbours already "
                "populated\n"
                "        }\n")
        assert gate in good_def
        broken = good_def.replace(gate, "", 1)
        broken = broken.replace(
            "            });\n    }\n",
            "            });\n" + gate + "    }\n", 1)
        assert broken != good_def
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"gate-after-initialize drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        definition.write_text(good_def)

        # (c) gate stays before initialize but its block is emptied;
        # the exact '|| states.isEmpty()) { return;' fragment is
        # carried by a second, post-initialize condition. Separate
        # gate/return fragments + order check passed this, yet
        # flag-OFF still wires FastMap (invalid A/B). Only a
        # contiguous gate-with-its-return fragment catches it.
        broken = good_def.replace(
            "|| states.isEmpty()) {\n"
            "            return; // vanilla neighbours already "
            "populated\n        }",
            "|| states.isEmpty()) {\n        }", 1)
        broken = broken.replace(
            "            });\n    }\n",
            "            });\n"
            "        if (states == null || states.isEmpty()) {\n"
            "            return;\n        }\n    }\n", 1)
        assert broken != good_def
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"gate-return-unbound drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        definition.write_text(good_def)

        # (d) same unbound-gate shape in StateHolder: gate block
        # emptied ('&& false'), skip fragment carried by a second
        # unconditional-on-singleton condition. Separate gate/skip
        # fragments passed this, yet flag-OFF non-singletons skip
        # neighbour population with patatasFastMap null (NPE on
        # with()). Only a contiguous gate-with-its-return fragment
        # catches it.
        broken = good_holder.replace(
            "if (org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()\n"
            "                && !this.isSingletonState()) {\n"
            "            return;\n        }",
            "if (org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()\n"
            "                && false) {\n        }\n"
            "        if (true\n"
            "                && !this.isSingletonState()) {\n"
            "            return;\n        }", 1)
        assert broken != good_holder
        holder.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"holder gate-return-unbound drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        holder.write_text(good_holder)

        # (e) same unbound-gate shape in the lookup: null-check,
        # FastMap return and vanilla fallback are separate
        # fragments, so swapping the two returns passes -- flag-ON
        # returns the cleared vanilla table (null) and
        # flag-OFF/singleton dereferences the null FastMap. Only
        # a contiguous null-check-with-its-return fragment
        # catches it.
        broken = good_holder.replace(
            "if (this.patatasFastMap != null) {\n"
            "                return this.patatasFastMap.neighbour"
            "(this.patatasIndex, propertyIndex, valueIndex);\n"
            "            }\n"
            "            return this.neighbors[propertyIndex]"
            "[valueIndex];",
            "if (this.patatasFastMap != null) {\n"
            "                return this.neighbors[propertyIndex]"
            "[valueIndex];\n"
            "            }\n"
            "            return this.patatasFastMap.neighbour"
            "(this.patatasIndex, propertyIndex, valueIndex);", 1)
        assert broken != good_holder
        holder.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"lookup nullcheck-unbound drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        holder.write_text(good_holder)

        # (f) holder accessors unscoped: 'return this.propertyKeys;'
        # and 'this.neighbors = null;' are file-wide fragments, so
        # moving each body to a dead method passes -- helper gets
        # keys=null (NPE flag-ON) or neighbours are never cleared
        # (RAM saving silently lost while 'engaged' logs). Only
        # scoping each body to its accessor catches it.
        for old, new in [
                ("    net.minecraft.world.level.block.state.properties"
                 ".Property<?>[] patatasPropertyKeys() {\n"
                 "        return this.propertyKeys;\n    }",
                 "    net.minecraft.world.level.block.state.properties"
                 ".Property<?>[] patatasPropertyKeys() {\n"
                 "        return null;\n    }\n"
                 "    net.minecraft.world.level.block.state.properties"
                 ".Property<?>[] patatasDeadKeys() {\n"
                 "        return this.propertyKeys;\n    }"),
                ("    void patatasClearNeighbors() {\n"
                 "        this.neighbors = null;\n    }",
                 "    void patatasClearNeighbors() {\n    }\n"
                 "    void patatasDeadClear() {\n"
                 "        this.neighbors = null;\n    }")]:
            broken = good_holder.replace(old, new, 1)
            assert broken != good_holder, old
            holder.write_text(broken)
            r = run(root)
            assert r.returncode == 2, \
                f"holder accessor-unscoped drift must fail loud: {r.stdout}"
            assert "hook incomplete" in r.stderr, r.stderr
            holder.write_text(good_holder)

        # (g) helper keys assignment unbound: only the bare call
        # 'some.patatasPropertyKeys()' is a fragment, so assigning
        # an empty array to keys and discarding the real keys
        # passes -- helper takes the singleton early-return,
        # FastMap is never wired, yet neighbours were skipped
        # flag-ON, so lookup falls through to the null vanilla
        # table (NPE on with()). Only a contiguous
        # assignment-with-its-call fragment catches it.
        broken = good_def.replace(
            "net.minecraft.world.level.block.state.properties"
            ".Property<?>[] keys =\n"
            "            some.patatasPropertyKeys();",
            "net.minecraft.world.level.block.state.properties"
            ".Property<?>[] keys = new net.minecraft.world.level"
            ".block.state.properties.Property<?>[0];\n"
            "            some.patatasPropertyKeys();", 1)
        assert broken != good_def
        definition.write_text(broken)
        r = run(root)
        assert r.returncode == 2, \
            f"keys-assignment-unbound drift must fail loud: {r.stdout}"
        assert "hook incomplete" in r.stderr, r.stderr
        definition.write_text(good_def)

        # Control / residual: a legit-looking conditional guard
        # must NOT false-positive. A semantic early return like
        # this (or if (patatasFastMap == null) return;) cannot be
        # told from a real vanilla guard without the generated
        # context, so it stays undetectable by design.
        guarded = good_holder.replace(
            "if (org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()",
            "if (neighbors == null) return;\n        "
            "if (org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()", 1)
        assert guarded != good_holder
        holder.write_text(guarded)
        r = run(root)
        assert r.returncode == 0, \
            f"conditional guard must not false-positive: {r.stderr}"
        holder.write_text(good_holder)

        r = run(root)  # restored sources still idempotent
        assert r.returncode == 0 and "already applied" in r.stdout

    # Decompiler-shape drift (CI #67, all 9 MC versions): return
    # expressions wrapped across lines / via a variable must still
    # hook (last return per method, expr preserved), and re-apply
    # must verify idempotent with the non-canonical expr.
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        (state / "StateHolder.java").write_text(HOLDER)
        wrapped = DEFINITION.replace(
            "return ImmutableList.copyOf(states.values());",
            "return ImmutableList.copyOf(\n"
            "            states.values());").replace(
            "return builder.build();",
            "Object built = builder.build();\n"
            "        return built;")
        assert wrapped != DEFINITION
        definition = state / "StateDefinition.java"
        definition.write_text(wrapped)
        r = run(root)
        assert r.returncode == 0, \
            f"wrapped-return shape must hook: {r.stderr}"
        out = definition.read_text()
        assert out.count("patatasInitFastMap(patatasStates);") == 2
        assert "var patatasStates = ImmutableList.copyOf( " \
            "states.values());" in out, out
        assert "var patatasStates = built;" in out, out
        r = run(root)
        assert r.returncode == 0 and "already applied" in r.stdout, \
            r.stdout + r.stderr

    # Holder shape drift (CI #68, 1.21.x): neighbour field/index
    # names differ; detection must wire branch+clear with the
    # detected names and verify idempotent.
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        holder = state / "StateHolder.java"
        variant = HOLDER.replace(
            "    protected final O owner;",
            "    protected final O owner;\n"
            "    private final Property<?>[] keys;").replace(
            "private S[][] neighbors;",
            "private S[][] neighbours;").replace(
            "return this.neighbors[propertyIndex][valueIndex];",
            "return this.neighbours[i][j];").replace(
            "this.neighbors = neighbors;",
            "this.neighbours = neighbors;")
        assert variant != HOLDER
        holder.write_text(variant)
        (state / "StateDefinition.java").write_text(DEFINITION)
        r = run(root)
        assert r.returncode == 0, \
            f"holder variant must hook: {r.stderr}"
        out = holder.read_text()
        assert "neighbour(this.patatasIndex, i, j)" in out, out
        assert "return this.neighbours[i][j];" in out, out
        assert "this.neighbours = null;" in out, out
        assert "return this.keys;" in out, out
        r = run(root)
        assert r.returncode == 0 and "already applied" in r.stdout, \
            r.stdout + r.stderr

    # CI #69 shape: every 1.21.x leg found 0 plain returns.
    # Expression index + no this. + cast must hook, branch and
    # fallback carrying the same expressions, idempotent after.
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        holder = state / "StateHolder.java"
        variant = HOLDER.replace(
            "return this.neighbors[propertyIndex][valueIndex];",
            "return (S) neighbors[propertyIndex]"
            "[property.getInternalIndex(value)];")
        assert variant != HOLDER
        holder.write_text(variant)
        (state / "StateDefinition.java").write_text(DEFINITION)
        r = run(root)
        assert r.returncode == 0, f"expr-index variant: {r.stderr}"
        out = holder.read_text()
        assert ("neighbour(this.patatasIndex, propertyIndex, "
                "property.getInternalIndex(value))") in out, out
        assert ("return (S) neighbors[propertyIndex]"
                "[property.getInternalIndex(value)];") in out, out
        r = run(root)
        assert r.returncode == 0 and "already applied" in r.stdout, \
            r.stdout + r.stderr
        # Drift must print the context into the log (stderr), not
        # only dump a runner file that vanishes (CI #69).
        holder.write_text(HOLDER.replace(
            "return this.neighbors[propertyIndex][valueIndex];",
            "return null;"))
        r = run(root)
        assert r.returncode == 2, r.stdout + r.stderr
        assert "setValueInternal" in r.stderr, r.stderr
        assert "return null;" in r.stderr, r.stderr

    # CI #71 shape (all 1.21.x): neighbours is Map<Property<?>, S[]>,
    # return this.neighbours.get(property)[internalIndex]; no
    # Property[] field (keys from values map), no initializeNeighbors
    # method. Branch must scan keys, clear must null neighbours,
    # re-apply idempotent; stripped branch must fail loud.
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        holder = state / "StateHolder.java"
        variant = """package net.minecraft.world.level.block.state;
public class StateHolder<O, S extends StateHolder<O, S>> {
    protected final O owner;
    private final ImmutableMap<Property<?>, Comparable<?>> values;
    private Map<Property<?>, S[]> neighbours;
    private <T extends Comparable<T>> S setValueInternal(
            Property<T> property, T value) {
        int internalIndex = property.getInternalIndex(value);
        return this.neighbours.get(property)[internalIndex];
    }
    public boolean isSingletonState() { return false; }
}
"""
        holder.write_text(variant)
        (state / "StateDefinition.java").write_text(DEFINITION)
        r = run(root)
        assert r.returncode == 0, f"map variant must hook: {r.stderr}"
        out = holder.read_text()
        assert "patatasKeys[patatasP] == property" in out, out
        assert ("neighbour(this.patatasIndex, patatasP, "
                "internalIndex)") in out, out
        assert ("return this.neighbours.get(property)"
                "[internalIndex];") in out, out
        assert "this.neighbours = null;" in out, out
        assert "this.values.keySet().toArray(" in out, out
        r = run(root)
        assert r.returncode == 0 and "already applied" in r.stdout, \
            r.stdout + r.stderr
        holder.write_text(out.replace(
            "patatasKeys[patatasP] == property",
            "patatasKeys[patatasP] == null"))
        r = run(root)
        assert r.returncode == 2, \
            f"stripped map branch must fail loud: {r.stdout}"

    # CI #72 shape (1.21.x definition): no create*States methods,
    # states built in constructor. Hook must land at constructor
    # tail on the states field, idempotent, stripped call fails.
    with tempfile.TemporaryDirectory() as td:
        root = pathlib.Path(td)
        state = root / STATE
        state.mkdir(parents=True)
        (state / "StateHolder.java").write_text(HOLDER)
        definition = state / "StateDefinition.java"
        definition.write_text("""package net.minecraft.world.level.block.state;
public class StateDefinition<O, S extends StateHolder<O, S>> {
    private final O owner;
    private final ImmutableList<S> states;
    public StateDefinition(O owner, Object factory) {
        this.owner = owner;
        this.states = ImmutableList.copyOf(factory);
    }
    public ImmutableList<S> getPossibleStates() { return this.states; }
}
""")
        r = run(root)
        assert r.returncode == 0, f"ctor variant must hook: {r.stderr}"
        out = definition.read_text()
        assert "patatasInitFastMap(this.states);" in out, out
        assert out.count("patatasInitFastMap(this.states);") == 1, out
        r = run(root)
        assert r.returncode == 0 and "already applied" in r.stdout, \
            r.stdout + r.stderr
        definition.write_text(out.replace(
            "patatasInitFastMap(this.states);", ""))
        r = run(root)
        assert r.returncode == 2, \
            f"stripped ctor call must fail loud: {r.stdout}"

    print("OK: apply/idempotent/check/partial-holder/partial-definition/"
          "partial-setter/nullcheck/clear/index-decl/both-in-multi/"
          "gate-negation/return-strip/fallback/skip-return/sizes/"
          "valueindex/helper-returns/commented-out/early-return-"
          "unreachable/creation-temp-return/helper-scope-gate-order/"
          "gate-return-bind/holder-gate-bind/lookup-bind/"
          "holder-accessor-scope/keys-assign-bind/"
          "conditional-guard-ok/expr-index-return/drift-context-log/"
          "map-neighbours-1.21")
    return 0


if __name__ == "__main__":
    sys.exit(main())
