#!/usr/bin/env python3
"""Mirror-test of AutosaveStaggerPolicy (no JDK on this VM).

Re-implements slotFor()/isDue()/ticksUntilDue() with constants
(including the splitmix64 hex multipliers) parsed from the Java
source, so drift fails. Java long overflow is emulated with a
64-bit mask; >>> is a logical shift on the masked value.
Invariants: disabled/tiny-interval == stock burst (phase 0
only); enabled due exactly once per interval at the own slot;
wait always in [0, interval) (crash-loss bound = stock);
slots spread (no burst-sized slot for sequential keys).
"""
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = (ROOT / "prototype/src/main/java/org/dreeam/leaf/chunk"
       / "AutosaveStaggerPolicy.java").read_text()

assert "DEFAULT_ENABLED = false" in SRC, "must stay default-off"
assert not re.search(r"\b(?:enabled|DEFAULT_ENABLED)\s*=\s*true\b", SRC)


def const(name):
    m = re.search(rf"{name}\s*=\s*([0-9]+)", SRC)
    assert m, f"constant {name} not found in Java source"
    return int(m.group(1))


DEFAULT_IV = const("DEFAULT_INTERVAL_TICKS")
MIN_IV = const("MIN_INTERVAL_TICKS")
HEX = [int(h, 16) for h in re.findall(r"0x([0-9A-Fa-f]+)L", SRC)]
assert len(HEX) == 3, f"splitmix constants drifted: {HEX}"
ADD, MUL1, MUL2 = HEX
SHIFTS = [int(s) for s in re.findall(r">>>\s*([0-9]+)", SRC)]
assert SHIFTS == [30, 27, 31, 1], f"shifts drifted: {SHIFTS}"
MASK = (1 << 64) - 1


def slot(key, iv):
    if iv <= 0:
        return -1
    z = (key + ADD) & MASK
    z = ((z ^ (z >> 30)) * MUL1) & MASK
    z = ((z ^ (z >> 27)) * MUL2) & MASK
    z ^= z >> 31
    return (z >> 1) % iv


def is_due(enabled, key, tick, iv):
    if iv <= 0:
        return False
    phase = tick % iv
    if not enabled or iv < MIN_IV:
        return phase == 0
    return slot(key, iv) == phase


def wait(enabled, key, tick, iv):
    if iv <= 0:
        return -1
    phase = tick % iv
    target = 0 if (not enabled or iv < MIN_IV) else slot(key, iv)
    return (target - phase) % iv


checks = 0


def eq(expected, got):
    global checks
    checks += 1
    assert expected == got, f"{expected} != {got}"


# Same cases as AutosaveStaggerPolicyTest.java.
eq(-1, slot(42, 0))
eq(-1, slot(42, -1))
eq(False, is_due(True, 42, 0, 0))
eq(False, is_due(False, 42, 0, -5))
eq(-1, wait(True, 42, 0, 0))
eq(True, is_due(False, 42, 0, DEFAULT_IV))
eq(True, is_due(False, 7, DEFAULT_IV, DEFAULT_IV))
eq(False, is_due(False, 42, 1, DEFAULT_IV))
eq(0, wait(False, 42, 0, DEFAULT_IV))
eq(DEFAULT_IV - 1, wait(False, 42, 1, DEFAULT_IV))
eq(True, is_due(True, 42, 0, MIN_IV - 1))
eq(False, is_due(True, 42, 1, MIN_IV - 1))

KEYS = (0, 1, -1, 42, -123456789, 2**63 - 1, -(2**63))
for k in KEYS:
    s = slot(k, DEFAULT_IV)
    assert 0 <= s < DEFAULT_IV
    eq(s, slot(k, DEFAULT_IV))
    due_at = [t for t in range(DEFAULT_IV)
              if is_due(True, k, t, DEFAULT_IV)]
    eq([s], due_at)
    for t in range(0, DEFAULT_IV, 97):  # sampled wait invariant
        w = wait(True, k, t, DEFAULT_IV)
        checks += 1
        assert 0 <= w < DEFAULT_IV
        assert (w == 0) == is_due(True, k, t, DEFAULT_IV)
    eq(True, is_due(True, k, s - DEFAULT_IV, DEFAULT_IV))

# Spread: sequential keys and packed view-6 chunk coords.
counts = Counter(slot(k, DEFAULT_IV) for k in range(DEFAULT_IV))
checks += 1
assert len(counts) >= DEFAULT_IV // 2, len(counts)
assert max(counts.values()) <= 20, max(counts.values())
packed = [((x & 0xFFFFFFFF) << 32) | (z & 0xFFFFFFFF)
          for x in range(-6, 7) for z in range(-6, 7)]
pcounts = Counter(slot(k, DEFAULT_IV) for k in packed)
checks += 1
assert len(pcounts) >= 150 and max(pcounts.values()) <= 4, \
    (len(pcounts), max(pcounts.values()))

# Sweep: exactly-once per interval + stock equivalence.
for iv in (1, MIN_IV - 1, MIN_IV, 100, 600):
    for k in KEYS + tuple(range(50)):
        for enabled in (False, True):
            due = sum(is_due(enabled, k, t, iv) for t in range(iv))
            checks += 1
            assert due == 1, (enabled, k, iv, due)
            if not enabled or iv < MIN_IV:
                assert is_due(enabled, k, 0, iv)
                assert wait(enabled, k, 1 % iv, iv) == (iv - 1) % iv

print(f"AutosaveStaggerPolicy mirror OK ({checks} checks, "
      f"interval {DEFAULT_IV}, min {MIN_IV}, "
      f"distinct slots {len(counts)}/{DEFAULT_IV} seq keys, "
      f"max/slot {max(counts.values())}, "
      f"view6 max/slot {max(pcounts.values())})")
