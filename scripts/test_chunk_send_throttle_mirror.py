#!/usr/bin/env python3
"""Mirror-test of ChunkSendThrottle (no JDK on this VM).

Re-implements allowedThisTick()/ticksToDrain() with constants
parsed from the Java source (drift fails), runs the Java test's
cases, then sweeps inputs checking invariants: result in
[0, pending]; disabled == stock (unlimited or verbatim cap);
enabled never 0 while pending, never above clamped cap, and
monotone non-increasing as MSPT rises.
"""
import math
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = (ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
       / "ChunkSendThrottle.java").read_text()

assert "DEFAULT_ENABLED = false" in SRC, "must stay default-off"
assert not re.search(r"\b(?:enabled|DEFAULT_ENABLED)\s*=\s*true\b", SRC)


def const(name, cast):
    m = re.search(rf"{name}\s*=\s*([0-9.]+)", SRC)
    assert m, f"constant {name} not found in Java source"
    return cast(m.group(1))


FULL = const("FULL_MSPT", float)
QUARTER = const("QUARTER_MSPT", float)
DEFAULT_CAP = const("DEFAULT_CAP", int)
MAX_CAP = const("MAX_CAP", int)
MIN_CAP = const("MIN_CAP", int)
assert FULL < QUARTER and 1 <= MIN_CAP <= DEFAULT_CAP <= MAX_CAP


def allowed(enabled, cap, pending, mspt):
    if pending <= 0:
        return 0
    if not enabled:
        return pending if cap <= 0 else min(cap, pending)
    c = DEFAULT_CAP if cap <= 0 else min(MAX_CAP, cap)
    if not (mspt > 0.0) or math.isinf(mspt) or mspt <= FULL:
        scaled = c
    elif mspt <= QUARTER:
        scaled = (c + 1) // 2
    else:
        scaled = (c + 3) // 4
    return min(pending, max(MIN_CAP, scaled))


def drain(pending, cap):
    if pending <= 0:
        return 0
    if cap <= 0:
        return -1
    return (pending + cap - 1) // cap


checks = 0


def eq(expected, got):
    global checks
    checks += 1
    assert expected == got, f"{expected} != {got}"


# Same cases as ChunkSendThrottleTest.java.
eq(169, allowed(False, 0, 169, 60.0))
eq(169, allowed(False, -1, 169, 60.0))
eq(4, allowed(False, 4, 169, 60.0))
eq(99, allowed(False, 99, 169, 60.0))
eq(3, allowed(False, 4, 3, 60.0))
eq(0, allowed(False, 4, 0, 60.0))
eq(0, allowed(True, 4, -5, 60.0))
eq(8, allowed(True, 8, 169, 20.0))
eq(8, allowed(True, 8, 169, 35.0))
eq(4, allowed(True, 8, 169, 40.0))
eq(4, allowed(True, 8, 169, 45.0))
eq(2, allowed(True, 8, 169, 60.0))
eq(3, allowed(True, 5, 169, 40.0))
eq(2, allowed(True, 5, 169, 60.0))
eq(1, allowed(True, 1, 169, 60.0))
eq(1, allowed(True, 2, 169, 60.0))
eq(DEFAULT_CAP, allowed(True, 0, 169, 20.0))
eq(1, allowed(True, 0, 169, 60.0))
eq(MAX_CAP, allowed(True, 99, 169, 20.0))
eq(8, allowed(True, 8, 169, float("nan")))
eq(8, allowed(True, 8, 169, float("inf")))
eq(8, allowed(True, 8, 169, 0.0))
eq(8, allowed(True, 8, 169, -5.0))
eq(43, drain(169, 4))
eq(169, drain(169, 1))
eq(1, drain(3, 4))
eq(0, drain(0, 4))
eq(-1, drain(169, 0))

# Invariant sweep.
MSPTS = (float("nan"), -5.0, 0.0, 10.0, 35.0, 35.1, 45.0,
         45.1, 60.0, 500.0, float("inf"))
for cap in (-1, 0, 1, 2, 4, 5, 8, 16, 17, 99):
    for pending in (-1, 0, 1, 3, 49, 169, 10000):
        prev = None
        for mspt in (10.0, 35.0, 40.0, 45.0, 60.0, 500.0):
            got = allowed(True, cap, pending, mspt)
            checks += 1
            if prev is not None:
                assert got <= prev, (cap, pending, mspt, got, prev)
            prev = got
        for mspt in MSPTS:
            for enabled in (False, True):
                got = allowed(enabled, cap, pending, mspt)
                checks += 1
                assert 0 <= got <= max(0, pending), (got, pending)
                if pending > 0 and not enabled:
                    assert got == (pending if cap <= 0
                                   else min(cap, pending))
                if pending > 0 and enabled:
                    clamped = DEFAULT_CAP if cap <= 0 \
                        else min(MAX_CAP, cap)
                    assert MIN_CAP <= got <= clamped, (got, clamped)
        # Drain: exact ceil, and simulating it empties the queue.
        for c in (1, 2, 4, 16):
            t = drain(pending, c)
            checks += 1
            if pending <= 0:
                assert t == 0
            else:
                assert (t - 1) * c < pending <= t * c, (pending, c, t)

print(f"ChunkSendThrottle mirror OK ({checks} checks, "
      f"full<={FULL}ms half<={QUARTER}ms quarter above, "
      f"default cap {DEFAULT_CAP}, max {MAX_CAP}, floor {MIN_CAP})")
