#!/usr/bin/env python3
"""Mirror-test of ThermalShedPolicy (no JDK on this VM).

Re-implements decide()/maxSimulation() with constants parsed
from the Java source, so drift fails. Invariants: disabled ==
stock (level 0); bad sensor holds current level; entry/exit
hysteresis bands hold (no flap under sensor wobble); level
non-decreasing in temperature; cap never above configured/view
and never below the floor of 3.
"""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = (ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
       / "ThermalShedPolicy.java").read_text()
VIEW = (ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
        / "ViewDistancePolicy.java").read_text()

assert "DEFAULT_ENABLED = false" in SRC, "must stay default-off"
assert not re.search(r"\b(?:enabled|DEFAULT_ENABLED)\s*=\s*true\b", SRC)


def const(name, text=SRC):
    m = re.search(rf"{name}\s*=\s*(-?[0-9]+)", text)
    assert m, f"constant {name} not found in Java source"
    return int(m.group(1))


MAX_LEVEL = const("MAX_LEVEL")
E1, X1 = const("ENTER_LEVEL1_TENTHS"), const("EXIT_LEVEL1_TENTHS")
E2, X2 = const("ENTER_LEVEL2_TENTHS"), const("EXIT_LEVEL2_TENTHS")
LO, HI = const("MIN_VALID_TENTHS"), const("MAX_VALID_TENTHS")
MIN_SIM, MAX_VIEW = const("MIN", VIEW), const("MAX", VIEW)
assert X1 < E1 <= X2 < E2, "hysteresis bands must be ordered"


def decide(enabled, current, temp):
    current = max(0, min(MAX_LEVEL, current))
    if not enabled:
        return 0
    if temp < LO or temp > HI:
        return current
    if temp >= E2:
        return 2
    if current == 2 and temp >= X2:
        return 2
    if temp >= E1:
        return 1
    if current >= 1 and temp >= X1:
        return 1
    return 0


def clamp_sim(sim, view):
    v = max(MIN_SIM, min(MAX_VIEW, view))
    return max(MIN_SIM, min(v, sim))


def max_sim(level, configured, view):
    ceiling = clamp_sim(configured, view)
    if level <= 0:
        return ceiling
    if level == 1:
        return max(MIN_SIM, ceiling - 1)
    return MIN_SIM


checks = 0


def eq(want, got, label=""):
    global checks
    checks += 1
    assert want == got, f"{label}: {want} != {got}"


# Disabled = stock at any level/temperature.
for lvl in range(-2, 5):
    for t in range(-400, 1201, 7):
        eq(0, decide(False, lvl, t), "disabled")
# Entry/exit edges.
eq(0, decide(True, 0, E1 - 1)); eq(1, decide(True, 0, E1))
eq(1, decide(True, 0, E2 - 1)); eq(2, decide(True, 0, E2))
eq(1, decide(True, 1, X1)); eq(0, decide(True, 1, X1 - 1))
eq(2, decide(True, 2, X2)); eq(1, decide(True, 2, X2 - 1))
eq(0, decide(True, 2, X1 - 1))
# No flap: +-0.3 C wobble around either entry threshold.
for entry, want in ((E1, 1), (E2, 2)):
    lvl = 0
    for i in range(200):
        lvl = decide(True, lvl, entry + (3 if i % 2 == 0 else -3))
        eq(want, lvl, "flap")
# Bad sensor holds clamped current level.
for bad in (LO - 1, HI + 1, -2**31, 2**31 - 1):
    for cur in range(-2, 5):
        eq(max(0, min(MAX_LEVEL, cur)), decide(True, cur, bad),
           "bad sensor")
# Sweep: range + monotonic in temperature per current level.
for cur in range(0, MAX_LEVEL + 1):
    prev = 0
    for t in range(LO, HI + 1):
        d = decide(True, cur, t)
        assert 0 <= d <= MAX_LEVEL, f"range {d}"
        assert d >= prev, f"not monotonic cur={cur} t={t}"
        prev = d
        checks += 1
# Caps over the whole config space.
for configured in range(-2, 36):
    for view in range(-2, 36):
        ceiling = clamp_sim(configured, view)
        caps = [max_sim(lvl, configured, view)
                for lvl in range(-1, 5)]
        eq(ceiling, caps[0], "level<=0 cap")
        eq(ceiling, caps[1], "level0 cap")
        assert all(MIN_SIM <= c <= ceiling for c in caps), caps
        assert caps == sorted(caps, reverse=True), caps
        checks += 2
# Phone pairs: 6/4 sheds 4->3->3; 6/3 already at floor.
eq(4, max_sim(0, 4, 6)); eq(3, max_sim(1, 4, 6))
eq(3, max_sim(2, 4, 6)); eq(3, max_sim(2, 3, 6))

print(f"thermal shed mirror OK ({checks} checks, "
      f"E1/X1={E1}/{X1} E2/X2={E2}/{X2} tenths C)")
