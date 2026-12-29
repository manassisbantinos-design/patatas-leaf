#!/usr/bin/env python3
"""Mirror-test of ChunkPolicyCaller (no JDK on this VM).

Re-implements the seam + governor/thermal composition with
constants parsed from the Java sources, so drift fails; also
asserts structural markers in the Java (min composition,
both-off reset, counter reset on change). Invariants: both-off
== stock ceiling with state reset; result always in
[MIN, ceiling]; governor steps down only after MIN_OVER
consecutive over samples and restores only after cooldown +
MIN_UNDER under samples; hysteresis band / invalid MSPT reset
evidence; thermal cap composes by min and bad sensor holds;
sustained overload never goes below the floor. This mirrors
logic only — Java compile/run is the CI prototype-test gate.
Run: python3 scripts/test_chunk_policy_caller_mirror.py
"""
import math
import random
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CHUNK = ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
CALLER = (CHUNK / "ChunkPolicyCaller.java").read_text()
GOV = (CHUNK / "SimulationDistanceGovernor.java").read_text()
THERM = (CHUNK / "ThermalShedPolicy.java").read_text()
VIEW = (CHUNK / "ViewDistancePolicy.java").read_text()

for marker in ("Math.min(governor, thermalCap)",
               "if (!governorActive && !thermalActive)",
               "consecutiveOver = 0;\n            consecutiveUnder = 0;\n"
               "            ticksSinceLastChange = 0;",
               "ThermalShedPolicy.decide(true, thermalLevel",
               "if (result > current) result = current + 1;",
               "SimulationDistanceGovernor.decide("):
    assert marker in CALLER, f"caller marker missing: {marker!r}"
assert not re.search(r"\b(?:enabled|DEFAULT_ENABLED)\s*=\s*true\b",
                     CALLER)


def const(name, text, cast=int):
    m = re.search(rf"{name}\s*=\s*(-?[0-9]+(?:\.[0-9]+)?)", text)
    assert m, f"constant {name} not found"
    return cast(m.group(1))


MIN_SIM, MAX_VIEW = const("MIN", VIEW), const("MAX", VIEW)
STEP_DOWN = const("STEP_DOWN_MSPT", GOV, float)
STEP_UP = const("STEP_UP_MSPT", GOV, float)
MIN_OVER = const("MIN_OVER_SAMPLES", GOV)
MIN_UNDER = const("MIN_UNDER_SAMPLES", GOV)
COOLDOWN = const("COOLDOWN_TICKS", GOV)
MAX_LEVEL = const("MAX_LEVEL", THERM)
E1, X1 = const("ENTER_LEVEL1_TENTHS", THERM), const(
    "EXIT_LEVEL1_TENTHS", THERM)
E2, X2 = const("ENTER_LEVEL2_TENTHS", THERM), const(
    "EXIT_LEVEL2_TENTHS", THERM)
LO, HI = const("MIN_VALID_TENTHS", THERM), const(
    "MAX_VALID_TENTHS", THERM)


def clamp_sim(sim, view):
    v = max(MIN_SIM, min(MAX_VIEW, view))
    return max(MIN_SIM, min(v, sim))


def governor(enabled, current, configured, view, mspt, over,
             under, ticks):
    ceiling = clamp_sim(configured, view)
    if not enabled:
        return ceiling
    current = max(MIN_SIM, min(ceiling, current))
    if not mspt > 0 or math.isinf(mspt):
        return current
    if ticks < COOLDOWN:
        return current
    if mspt > STEP_DOWN and over >= MIN_OVER and current > MIN_SIM:
        return current - 1
    if mspt < STEP_UP and under >= MIN_UNDER and current < ceiling:
        return current + 1
    return current


def thermal_decide(enabled, level, temp):
    level = max(0, min(MAX_LEVEL, level))
    if not enabled:
        return 0
    if temp < LO or temp > HI:
        return level
    if temp >= E2:
        return 2
    if level == 2 and temp >= X2:
        return 2
    if temp >= E1:
        return 1
    if level >= 1 and temp >= X1:
        return 1
    return 0


def thermal_cap(level, configured, view):
    ceiling = clamp_sim(configured, view)
    if level <= 0:
        return ceiling
    if level == 1:
        return max(MIN_SIM, ceiling - 1)
    return MIN_SIM


class Caller:
    def __init__(self):
        self.reset()

    def reset(self):
        self.level = self.over = self.under = 0
        self.ticks = COOLDOWN

    def sample(self, gov_on, therm_on, current, configured, view,
               mspt, temp, sample_ticks):
        ceiling = clamp_sim(configured, view)
        if not gov_on and not therm_on:
            self.reset()
            return ceiling
        current = max(MIN_SIM, min(ceiling, current))
        self.ticks = min(COOLDOWN, self.ticks + max(
            0, min(COOLDOWN, sample_ticks)))
        if gov_on and mspt > 0 and not math.isinf(mspt) \
                and mspt > STEP_DOWN:
            self.over, self.under = self.over + 1, 0
        elif gov_on and mspt > 0 and not math.isinf(mspt) \
                and mspt < STEP_UP:
            self.under, self.over = self.under + 1, 0
        else:
            self.over = self.under = 0
        self.level = thermal_decide(True, self.level, temp) \
            if therm_on else 0
        result = max(MIN_SIM, min(ceiling, min(
            governor(gov_on, current, configured, view, mspt,
                     self.over, self.under, self.ticks),
            thermal_cap(self.level, configured, view))))
        if result > current:
            result = current + 1
        if result != current:
            self.over = self.under = self.ticks = 0
        return result


checks = 0


def check(cond, msg):
    global checks
    checks += 1
    assert cond, msg


# Both-off = stock + reset, any garbage inputs.
for configured, view in [(3, 6), (4, 6), (32, 4), (0, 0), (99, 99)]:
    c = Caller()
    c.level, c.over = 2, 9
    check(c.sample(False, False, 3, configured, view,
                   float("nan"), 9999, -5)
          == clamp_sim(configured, view), "both-off stock")
    check((c.level, c.over, c.under) == (0, 0, 0), "both-off reset")

# Governor down after exactly MIN_OVER, up after cooldown+under.
c, sim = Caller(), 5
for i in range(MIN_OVER - 1):
    sim = c.sample(True, False, sim, 5, 6, 50.0, 300, 20)
    check(sim == 5, "no early step-down")
sim = c.sample(True, False, sim, 5, 6, 50.0, 300, 20)
check(sim == 4 and c.ticks == 0 and c.over == 0, "step-down+reset")
for _ in range(COOLDOWN // 20 - 1):
    sim = c.sample(True, False, sim, 5, 6, 20.0, 300, 20)
    check(sim == 4, "cooldown blocks restore")
for _ in range(MIN_UNDER + 2):
    sim = c.sample(True, False, sim, 5, 6, 20.0, 300, 20)
check(sim == 5, "restore after cooldown")

# Band / invalid MSPT wipe evidence (no accumulated step-down).
for bad in (40.0, float("nan"), float("inf"), 0.0, -1.0):
    c, sim = Caller(), 5
    for mspt in (50.0, 50.0, bad, 50.0, 50.0):
        sim = c.sample(True, False, sim, 5, 6, mspt, 300, 20)
    check(sim == 5, f"evidence reset by {bad}")

# Thermal-only composition + bad sensor hold + off restores.
c = Caller()
check(c.sample(False, True, 5, 5, 6, 20.0, 420, 20) == 4, "L1 cap")
check(c.sample(False, True, 4, 5, 6, 20.0, 450, 20) == 3, "L2 cap")
check(c.sample(False, True, 3, 5, 6, 20.0, -2**31, 20) == 3,
      "bad sensor holds shed")
check(c.sample(False, False, 3, 5, 6, 20.0, 450, 20) == 5,
      "off restores stock")
# Thermal-only restore stepwise despite wide cap gap.
c = Caller()
check(c.sample(False, True, 3, 6, 6, 20.0, 390, 20) == 4,
      "cool restore +1 not jump to ceiling")
c = Caller()
check(c.sample(False, True, 8, 8, 10, 20.0, 460, 20) == 3,
      "L2 shed immediate")
check(c.sample(False, True, 3, 8, 10, 20.0, 410, 20) == 4,
      "L2->L1 restore +1 not cap 7")

# Random soak: bounds + floor under sustained overload/hot.
rng = random.Random(20261229)
for _ in range(4000):
    c = Caller()
    configured, view = rng.randint(0, 40), rng.randint(0, 40)
    sim = clamp_sim(configured, view)
    ceiling = sim
    for _ in range(rng.randint(1, 80)):
        gov_on, therm_on = rng.random() < 0.8, rng.random() < 0.8
        prev = sim
        sim = c.sample(gov_on, therm_on,
                       sim, configured, view,
                       rng.choice([10.0, 34.0, 40.0, 46.0, 90.0,
                                   float("nan")]),
                       rng.choice([300, 410, 440, 470, -2**31]),
                       rng.choice([0, 20, 20, 1200, 10**9]))
        check(MIN_SIM <= sim <= max(MIN_SIM, ceiling),
              f"bounds sim={sim} ceiling={ceiling}")
        if gov_on or therm_on:
            check(sim <= max(MIN_SIM, min(ceiling, prev)) + 1,
                  f"active restore stepwise {prev}->{sim}")
        check(0 <= c.level <= MAX_LEVEL, "level bounds")
        check(0 <= c.ticks <= COOLDOWN, "cooldown bounds")
c, sim = Caller(), 8
for _ in range(500):
    sim = c.sample(True, True, sim, 8, 10, 99.0, 500, 20)
check(sim == MIN_SIM, "sustained overload floors, never below")

print(f"CHUNK POLICY CALLER MIRROR PASS: {checks} checks")
