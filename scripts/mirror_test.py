#!/usr/bin/env python3
"""Mirror-test of FastMap index math / memory estimate / config parse.

This VM has no JDK, so FastMap.java cannot be compiled here. This script
re-implements the exact formulas from FastMap.java / FerriteConfig.java
(mixed-radix strides, neighbour arithmetic, overflow rules, memory
estimate, boolean tokens) and runs the same cases as FastMapTest.java.
It validates the *math*, not the Java syntax — CI (JDK 25) still has to
compile and run the real test. Keep the three files in sync.

Run: python3 scripts/mirror_test.py
"""
import itertools
import math
import random
import sys

MAX_STATES = 2**31 - 1 - 8
checks = 0


def check(cond, label):
    global checks
    checks += 1
    if not cond:
        raise AssertionError(f"check failed: {label}")


def expect_throw(fn, label):
    global checks
    checks += 1
    try:
        fn()
    except (ValueError, OverflowError, IndexError):
        return
    raise AssertionError(f"expected exception: {label}")


# --- mirror of FastMap static math (Java int overflow -> OverflowError) ---

def strides_for(sizes):
    strides, stride = [], 1
    for p, size in enumerate(sizes):
        if size <= 0:
            raise ValueError(f"size<=0 at property {p}")
        strides.append(stride)
        stride *= size
        if stride > 2**31 - 1:
            raise OverflowError("multiplyExact overflow")
    return strides


def total_states(sizes):
    total = 1
    for size in sizes:
        if size <= 0:
            raise ValueError("size<=0")
        total *= size
        if total > 2**31 - 1:
            raise OverflowError("multiplyExact overflow")
    if total > MAX_STATES:
        raise ValueError("total > MAX_STATES")
    return total


def index_of(coords, sizes):
    if len(coords) != len(sizes):
        raise ValueError("coords length")
    strides = strides_for(sizes)
    index = 0
    for p, (c, size) in enumerate(zip(coords, sizes)):
        if not 0 <= c < size:
            raise IndexError(f"property {p} value {c} size {size}")
        index += c * strides[p]
    return index


def coords_of(index, sizes):
    strides = strides_for(sizes)
    if not 0 <= index < total_states(sizes):
        raise IndexError("index out of range")
    return [(index // strides[p]) % sizes[p] for p in range(len(sizes))]


def neighbour_index(index, prop, value, sizes):
    strides = strides_for(sizes)
    if not 0 <= index < total_states(sizes):
        raise IndexError("index out of range")
    if not 0 <= prop < len(sizes):
        raise IndexError("property out of range")
    if not 0 <= value < sizes[prop]:
        raise IndexError("value out of range")
    current = (index // strides[prop]) % sizes[prop]
    return index + (value - current) * strides[prop]


def align8(b):
    return (b + 7) & ~7


def estimated_bytes_for(sizes):
    states = total_states(sizes)
    return (align8(16 + 3 * 4)
            + align8(16 + 4 * states)
            + 2 * align8(16 + 4 * len(sizes)))


def vanilla_estimate(sizes):
    states = total_states(sizes)
    per_state = align8(16 + 4 * 4) + sum(sizes) * 40
    return states * per_state


def parse_config(raw):
    token = raw.strip().lower()
    if token in ("true", "yes", "on", "1"):
        return True
    if token in ("false", "no", "off", "0"):
        return False
    raise ValueError(f"invalid boolean: {raw!r}")


def parse_or_default(raw, fallback):
    if raw is None or not raw.strip():
        return fallback
    try:
        return parse_config(raw)
    except ValueError:
        return fallback


# --- cases mirroring FastMapTest.java ---

def main():
    # multi-property strides / neighbours
    sizes = [4, 2, 2]
    check(strides_for(sizes) == [1, 4, 8], "strides")
    idx = index_of([1, 0, 1], sizes)
    check(coords_of(neighbour_index(idx, 0, 3, sizes), sizes) == [3, 0, 1], "facing")
    check(coords_of(neighbour_index(idx, 1, 1, sizes), sizes) == [1, 1, 1], "powered")
    check(coords_of(neighbour_index(idx, 2, 0, sizes), sizes) == [1, 0, 0], "waterlogged")

    # exhaustive round-trip, asymmetric radices (same shape as Java test)
    for sizes in ([5, 3, 7, 2], [4, 2, 2], [1], [1, 1, 1], [9, 9, 9]):
        for i in range(total_states(sizes)):
            coords = coords_of(i, sizes)
            check(index_of(coords, sizes) == i, f"roundtrip {sizes} {i}")
            for p in range(len(sizes)):
                for v in range(sizes[p]):
                    n = neighbour_index(i, p, v, sizes)
                    check(neighbour_index(n, p, coords[p], sizes) == i,
                          f"neighbour roundtrip {sizes} {i} {p} {v}")
                    n_coords = coords_of(n, sizes)
                    check(all(n_coords[q] == (v if q == p else coords[q])
                              for q in range(len(sizes))),
                          f"only coord {p} changes {sizes} {i}")

    # no properties
    check(total_states([]) == 1, "empty total")
    check(index_of([], []) == 0 and coords_of(0, []) == [], "empty coords")

    # builder semantics: scrambled fill covers every slot exactly once
    sizes = [3, 2]
    filled = {}
    for coords in [(2, 1), (0, 0), (1, 1), (2, 0), (0, 1), (1, 0)]:
        i = index_of(list(coords), sizes)
        check(i not in filled, "no duplicate slot")
        filled[i] = coords
    check(len(filled) == total_states(sizes), "builder complete")

    # property/value helpers
    facing = ["north", "east", "south", "west"]
    powered = [False, True]
    possible = [facing, powered]
    check([len(v) for v in possible] == [4, 2], "sizesOf")
    coords = [possible[p].index(v) for p, v in enumerate(["west", True])]
    check(coords == [3, 1], "coordsForValues")
    expect_throw(lambda: facing.index("up"), "valueIndex missing")

    # large map sample (64^3), deterministic LCG like the Java test
    sizes = [64, 64, 64]
    check(total_states(sizes) == 262144, "large total")
    rng = random.Random(0x2545F491)
    for _ in range(20000):
        i = rng.randrange(total_states(sizes))
        p = rng.randrange(len(sizes))
        v = rng.randrange(sizes[p])
        n = neighbour_index(i, p, v, sizes)
        check(neighbour_index(n, p, coords_of(i, sizes)[p], sizes) == i, "large roundtrip")
        check(coords_of(n, sizes)[p] == v, "large coord")
    check(index_of([15] * 5, [16] * 5) == 1048576 - 1, "16^5 last index")

    # overflow: must throw, never wrap
    expect_throw(lambda: total_states([65536, 65536]), "overflow total")
    expect_throw(lambda: total_states([2**31 - 1, 2]), "overflow total 2")
    expect_throw(lambda: strides_for([65536, 65536]), "overflow strides")
    expect_throw(lambda: index_of([0, 0], [65536, 65536]), "overflow indexOf")
    check(total_states([1 << 15, 1 << 15]) == 1 << 30, "just under limit")
    check(strides_for([1 << 15, 1 << 15]) == [1, 1 << 15], "large strides")

    # invalid inputs
    expect_throw(lambda: total_states([0]), "size 0")
    expect_throw(lambda: total_states([-1]), "size -1")
    expect_throw(lambda: index_of([2], [2]), "coord out of range")
    expect_throw(lambda: index_of([0, 0], [2]), "arity")
    expect_throw(lambda: neighbour_index(2, 0, 0, [2]), "index out of range")
    expect_throw(lambda: neighbour_index(0, 1, 0, [2]), "property out of range")

    # memory estimate: exact values asserted in FastMapTest.java
    check(estimated_bytes_for([4, 2, 2]) == 176, "estimate 176")
    check(estimated_bytes_for([]) == 88, "estimate 88")
    per_state = estimated_bytes_for([64, 64, 64]) / 262144
    check(4.0 < per_state < 4.1, f"per-state ~4 bytes: {per_state}")
    block = [4, 2, 2, 3]
    check(estimated_bytes_for(block) < vanilla_estimate(block), "fastmap smaller")
    check(vanilla_estimate([8, 8]) > vanilla_estimate([8]), "vanilla grows")
    # whole-vanilla ballpark (illustrative only): ~28k blockstates is NOT
    # one map; per-block maps sum to states*4B + per-block overhead.
    check(math.isclose(estimated_bytes_for([16, 16]), 32 + align8(16 + 1024) + 2 * align8(24)),
          "estimate formula")

    # config parse
    for token in ("true", "TRUE", " True ", "yes", "on", "1"):
        check(parse_config(token) is True, f"parse {token!r}")
    for token in ("false", "FALSE", " no ", "off", "0"):
        check(parse_config(token) is False, f"parse {token!r}")
    expect_throw(lambda: parse_config("maybe"), "parse maybe")
    expect_throw(lambda: parse_config(""), "parse empty")
    check(parse_or_default(None, False) is False, "null fallback")
    check(parse_or_default("ture", False) is False, "typo fallback")
    check(parse_or_default("on", False) is True, "on parses")

    print(f"mirror_test OK ({checks} checks)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
