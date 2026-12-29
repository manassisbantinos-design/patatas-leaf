#!/usr/bin/env python3
"""Mirror-test of SimulationDistanceGovernor (no JDK on this VM).

Re-implements decide() with constants parsed from the Java source
(so a threshold edit in Java that is not mirrored here fails),
runs the Java test's cases, then sweeps inputs checking the
invariants: result in [3, min(configured, view) clamped], at most
one step from clamped current, disabled == configured clamped,
invalid MSPT / cooldown == no change.
"""
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = (ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
       / "SimulationDistanceGovernor.java").read_text()

assert "DEFAULT_ENABLED = false" in SRC, "must stay default-off"
assert not re.search(r"\b(?:enabled|DEFAULT_ENABLED)\s*=\s*true\b", SRC)


def const(name, cast):
    m = re.search(rf"{name}\s*=\s*([0-9.]+)", SRC)
    assert m, f"constant {name} not found in Java source"
    return cast(m.group(1))


STEP_DOWN = const("STEP_DOWN_MSPT", float)
STEP_UP = const("STEP_UP_MSPT", float)
MIN_OVER = const("MIN_OVER_SAMPLES", int)
MIN_UNDER = const("MIN_UNDER_SAMPLES", int)
COOLDOWN = const("COOLDOWN_TICKS", int)
assert STEP_UP < STEP_DOWN, "hysteresis band must be non-empty"
MIN_R, MAX_R = 3, 32  # ViewDistancePolicy.MIN/MAX


def clamp_view(v):
    return max(MIN_R, min(MAX_R, v))


def clamp_sim(sim, view):
    return max(MIN_R, min(clamp_view(view), sim))


def decide(enabled, current, configured, view, mspt, over, under, since):
    ceiling = clamp_sim(configured, view)
    if not enabled:
        return ceiling
    cur = max(MIN_R, min(ceiling, current))
    if not (mspt > 0.0) or math.isinf(mspt):
        return cur
    if since < COOLDOWN:
        return cur
    if mspt > STEP_DOWN and over >= MIN_OVER and cur > MIN_R:
        return cur - 1
    if mspt < STEP_UP and under >= MIN_UNDER and cur < ceiling:
        return cur + 1
    return cur


checks = 0


def eq(expected, got):
    global checks
    checks += 1
    assert expected == got, f"{expected} != {got}"


cd = COOLDOWN
# Same cases as SimulationDistanceGovernorTest.java.
eq(4, decide(False, 3, 4, 6, 60.0, 99, 0, cd))
eq(6, decide(False, 3, 10, 6, 60.0, 99, 0, cd))
eq(3, decide(True, 4, 4, 6, 60.0, 3, 0, cd))
eq(3, decide(True, 3, 4, 6, 60.0, 99, 0, cd))
eq(4, decide(True, 4, 4, 6, 60.0, 2, 0, cd))
eq(4, decide(True, 4, 4, 6, 45.0, 99, 0, cd))
eq(4, decide(True, 4, 4, 6, 60.0, 99, 0, cd - 1))
eq(3, decide(True, 3, 4, 6, 40.0, 0, 99, cd))
eq(4, decide(True, 3, 4, 6, 20.0, 0, 10, cd))
eq(3, decide(True, 3, 4, 6, 20.0, 0, 9, cd))
eq(4, decide(True, 4, 4, 6, 20.0, 0, 99, cd))
eq(4, decide(True, 4, 4, 6, float("nan"), 99, 99, cd))
eq(4, decide(True, 4, 4, 6, float("inf"), 99, 99, cd))
eq(32, (2 * 4 + 1) ** 2 - (2 * 3 + 1) ** 2)  # tickingChunksSaved(4,3)

# Invariant sweep.
for view in (2, 3, 6, 10, 99):
    for configured in (1, 3, 4, 6, 32, 99):
        ceiling = clamp_sim(configured, view)
        for current in (1, 3, 4, 6, 99):
            cur = max(MIN_R, min(ceiling, current))
            for mspt in (float("nan"), -1.0, 0.0, 20.0, 35.0, 40.0,
                         45.0, 60.0, float("inf")):
                for over, under, since in ((0, 0, cd), (99, 99, cd),
                                           (99, 99, 0), (3, 10, cd)):
                    for enabled in (False, True):
                        got = decide(enabled, current, configured,
                                     view, mspt, over, under, since)
                        checks += 1
                        assert MIN_R <= got <= ceiling, (got, ceiling)
                        if not enabled:
                            assert got == ceiling
                        else:
                            assert abs(got - cur) <= 1, (got, cur)
                            if since < COOLDOWN or not (mspt > 0) \
                                    or math.isinf(mspt):
                                assert got == cur

print(f"SimulationDistanceGovernor mirror OK ({checks} checks, "
      f"down>{STEP_DOWN}ms/{MIN_OVER} samples, "
      f"up<{STEP_UP}ms/{MIN_UNDER} samples, cooldown {COOLDOWN}t)")
