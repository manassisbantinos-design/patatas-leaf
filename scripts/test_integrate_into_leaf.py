#!/usr/bin/env python3
"""Integrate-script test on a fake Leaf tree (no JDK, no network).

Regression: the chunk package (governor/throttle/autosave/thermal)
was absent from integrate-into-leaf.sh, so those policies never
reached the jar and had no config module. Asserts every prototype
package + integration module is copied, chunk included, and that
running twice is idempotent. Run: python3 scripts/test_integrate_into_leaf.py
"""
import pathlib
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
checks = 0


def check(cond, msg):
    global checks
    checks += 1
    if not cond:
        print(f"FAIL: {msg}")
        sys.exit(1)


with tempfile.TemporaryDirectory() as tmp:
    leaf = pathlib.Path(tmp) / "leaf"
    opt = leaf / "leaf-server/src/main/java/org/dreeam/leaf/config/modules/opt"
    opt.mkdir(parents=True)
    for run in (1, 2):  # second run = idempotence
        r = subprocess.run(
            ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), str(leaf)],
            capture_output=True, text=True)
        check(r.returncode == 0, f"run {run} exit {r.returncode}: {r.stderr}")

    base = leaf / "leaf-server/src/main/java/org/dreeam/leaf"
    proto = ROOT / "prototype/src/main/java/org/dreeam/leaf"
    for pkg in sorted(d for d in proto.iterdir() if d.is_dir()):
        for src in sorted(pkg.glob("*.java")):
            dst = base / pkg.name / src.name
            check(dst.is_file(), f"missing copied {pkg.name}/{src.name}")
            check(dst.read_bytes() == src.read_bytes(),
                  f"copied bytes differ {pkg.name}/{src.name}")
    for src in sorted((ROOT / "integration").glob("*.java")):
        dst = opt / src.name
        check(dst.is_file(), f"missing copied module {src.name}")
        check(dst.read_bytes() == src.read_bytes(),
              f"copied bytes differ module {src.name}")

    chunk = sorted(p.name for p in (base / "chunk").glob("*.java"))
    check(chunk == ["AutosaveStaggerPolicy.java", "ChunkPolicyCaller.java",
                    "ChunkSendThrottle.java", "SectionSharingGate.java",
                    "SimulationDistanceGovernor.java",
                    "ThermalShedPolicy.java", "ViewDistancePolicy.java"],
          f"chunk package contents: {chunk}")
    check((opt / "ChunkPolicies.java").is_file(), "ChunkPolicies module copied")
    text = (opt / "ChunkPolicies.java").read_text()
    check("public static boolean enabled = false;" in text,
          "ChunkPolicies master default off")

    # Bad target must fail loud, not half-copy.
    r = subprocess.run(
        ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), tmp],
        capture_output=True, text=True)
    check(r.returncode != 0, "non-Leaf dir must fail")

print(f"INTEGRATE TEST PASS: {checks} checks")
