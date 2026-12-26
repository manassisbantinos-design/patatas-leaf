#!/usr/bin/env python3
"""Fixture test for apply-ferrite-nms.py partial-apply guard.

Vanilla-shaped mock StateHolder/StateDefinition in a temp tree; no
boot, no generated NMS. Run: python3 scripts/test_apply_ferrite_nms.py
Cases: apply, idempotent re-apply, --check writes nothing, marker
present but neighbour branch stripped -> exit 2 (was silent rc 0),
marker present but one patatasInitFastMap call stripped -> exit 2.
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
        assert "expected 2" in r.stderr, r.stderr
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

        r = run(root)  # restored sources still idempotent
        assert r.returncode == 0 and "already applied" in r.stdout

    print("OK: apply/idempotent/check/partial-holder/partial-definition/"
          "partial-setter/nullcheck/clear/index-decl")
    return 0


if __name__ == "__main__":
    sys.exit(main())
