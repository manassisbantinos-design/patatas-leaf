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
    # Old config API marker (26.1.2 and older).
    (leaf / "leaf-server/src/main/java/org/dreeam/leaf/config"
     / "ConfigModules.java").write_text("// old API\n")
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

    # New config API tree (Leaf 26.3, CI #71): ConfigClassInfo marker
    # must select integration-new, never the old/mid sets.
    leaf2 = pathlib.Path(tmp) / "leaf2"
    opt2 = leaf2 / "leaf-server/src/main/java/org/dreeam/leaf/config/modules/opt"
    opt2.mkdir(parents=True)
    cfg2 = leaf2 / "leaf-server/src/main/java/org/dreeam/leaf/config"
    (cfg2 / "ConfigModule.java").write_text("// new API\n")
    (cfg2 / "annotations").mkdir()
    (cfg2 / "annotations" / "ConfigClassInfo.java").write_text("// 26.3\n")
    r = subprocess.run(
        ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), str(leaf2)],
        capture_output=True, text=True)
    check(r.returncode == 0, f"new-API run exit {r.returncode}: {r.stderr}")
    check("config API: integration-new" in r.stdout,
          f"new-API selection logged: {r.stdout}")
    for src in sorted((ROOT / "integration-new").glob("*.java")):
        dst = opt2 / src.name
        check(dst.is_file() and dst.read_bytes() == src.read_bytes(),
              f"new-API module copied {src.name}")
        check("ConfigModules" not in dst.read_text().replace(
            "old ConfigModules API", ""),
              f"new-API module {src.name} must not use old API")
    # Mid config API tree (Leaf 26.2, CI #71): ConfigModule without
    # ConfigClassInfo must select integration-mid, never integration-new
    # (69 compile errors there) nor the old ConfigModules set.
    leaf_mid = pathlib.Path(tmp) / "leaf-mid"
    opt_mid = (leaf_mid / "leaf-server/src/main/java/org/dreeam/leaf"
               / "config/modules/opt")
    opt_mid.mkdir(parents=True)
    (leaf_mid / "leaf-server/src/main/java/org/dreeam/leaf/config"
     / "ConfigModule.java").write_text("// mid API 26.2\n")
    r = subprocess.run(
        ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), str(leaf_mid)],
        capture_output=True, text=True)
    check(r.returncode == 0, f"mid-API run exit {r.returncode}: {r.stderr}")
    check("config API: integration-mid" in r.stdout,
          f"mid-API selection logged: {r.stdout}")
    for src in sorted((ROOT / "integration-mid").glob("*.java")):
        dst = opt_mid / src.name
        check(dst.is_file() and dst.read_bytes() == src.read_bytes(),
              f"mid-API module copied {src.name}")
        check("ConfigClassInfo" not in dst.read_text(),
              f"mid-API module {src.name} must not use 26.3 annotations")
    # Unknown API (no marker) must fail loud, not guess.
    leaf3 = pathlib.Path(tmp) / "leaf3"
    (leaf3 / "leaf-server/src/main/java/org/dreeam/leaf/config/modules/opt"
     ).mkdir(parents=True)
    r = subprocess.run(
        ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), str(leaf3)],
        capture_output=True, text=True)
    check(r.returncode != 0, "unknown config API must fail")

    # Bad target must fail loud, not half-copy.
    r = subprocess.run(
        ["bash", str(ROOT / "scripts/integrate-into-leaf.sh"), tmp],
        capture_output=True, text=True)
    check(r.returncode != 0, "non-Leaf dir must fail")

# Compat-guard strip regression: '//' or '/*' inside a string literal
# must not hide a real force-on after it (old regex chain stripped
# comments first and ate the rest of the line/block). End-to-end on a
# fake tree: clean passes, hidden force-on fails, comment/string
# mentions of enabled=true still pass.
with tempfile.TemporaryDirectory() as tmp:
    root = pathlib.Path(tmp)
    (root / "scripts").mkdir()
    (root / "patches").mkdir()
    guard = root / "scripts/check-compat-defaults.py"
    guard.write_bytes((ROOT / "scripts/check-compat-defaults.py").read_bytes())
    modules = [f"Mod{i}" for i in range(10)]
    (root / "scripts/integrate-into-leaf.sh").write_text(
        "PACKAGES=(chunk)\nMODULES=(" + " ".join(modules) + ")\n")
    (root / "integration").mkdir()
    for name in modules:
        (root / f"integration/{name}.java").write_text(
            "public static boolean enabled = false;\n")
    chunk = root / "prototype/src/main/java/org/dreeam/leaf/chunk"
    chunk.mkdir(parents=True)
    for i in range(8):
        (chunk / f"P{i}.java").write_text(
            "public static final boolean DEFAULT_ENABLED = false;\n")

    def guard_rc():
        return subprocess.run(
            ["python3", str(guard)], capture_output=True, text=True)

    check(guard_rc().returncode == 0, "compat guard clean tree must pass")
    victim = root / "integration/Mod0.java"
    clean = victim.read_text()
    for plant, want_fail, label in (
        ('String u = "https://x"; enabled = true;\n', True,
         "'//' in string hides force-on"),
        ('String u = "/*"; enabled = true; String v = "*/";\n', True,
         "'/*' in string hides force-on"),
        ('// enabled = true\nString s = "enabled = true";\n', False,
         "comment/string mention must not trip guard"),
        # Ambiguous string-boolean coercion: quoted "false"/"0"/"off"
        # must never enable a boost via presence/truthiness.
        ('enabled = config.getString("x.enabled", "false") != null;\n',
         True, "getString presence must not enable boost"),
        ('String s = "false"; enabled = !s.isEmpty();\n', True,
         "non-empty string must not enable boost"),
        ('enabled = Boolean.getBoolean("x.enabled");\n', True,
         "Boolean.getBoolean reads system property, not config"),
        ('// enabled = !s.isEmpty()\n', False,
         "comment mention of coercion must not trip guard"),
        ('enabled = config.getBoolean("x.enabled", enabled);\n', False,
         "typed getBoolean with false default must pass"),
        # Force-on spellings beyond `enabled = true`: sub-policy
        # flags, |= and Boolean.TRUE arm a boost just the same.
        ('simulationGovernor = true;\n', True,
         "sub-flag force-on must fail"),
        ('sendThrottle = Boolean.TRUE;\n', True,
         "Boolean.TRUE force-on must fail"),
        ('enabled |= true;\n', True, "|= true force-on must fail"),
        ('enabled = !false;\n', True, "!false force-on must fail"),
        ('enabled = configFlag || true;\n', True,
         "|| true force-on must fail"),
        ('setBoostEnabled(!false);\n', True,
         "setEnabled(!false) must fail"),
        ('simulationGovernor = config.getBoolean("x", simulationGovernor);\n',
         False, "typed getBoolean for sub-flag must pass"),
        ('enabled = !Boolean.FALSE;\n', True,
         "!Boolean.FALSE force-on must fail"),
        ('setBoostEnabled(Boolean.TRUE);\n', True,
         "setEnabled(Boolean.TRUE) must fail"),
        ('enabled = Boolean.valueOf("true");\n', True,
         'valueOf("true") literal force-on must fail'),
        ('String u = "https://x"; enabled = Boolean.parseBoolean("true");\n',
         True, "'//' in string hides literal-parse force-on"),
        ('// enabled = Boolean.valueOf("true")\n', False,
         "comment mention of literal parse must not trip guard"),
        ('enabled = Boolean.parseBoolean(configValue);\n', False,
         "strict parse of config value must pass"),
        ('enabled = Boolean.valueOf("TRUE");\n', True,
         'valueOf("TRUE") is case-insensitive force-on must fail'),
        ('enabled ^= true;\n', True, "^= true toggles false->true must fail"),
        ('enabled = debug ? true : configFlag;\n', True,
         "ternary literal-true branch must fail"),
        ('enabled = config.getBoolean("x.enabled", false);\n', False,
         "typed getBoolean false default (no ternary) must pass"),
        ('enabled = v.equalsIgnoreCase("yes");\n', True,
         "YAML yes spelling must not enable boost"),
        ('enabled = "on".equals(v);\n', True,
         "YAML on spelling must not enable boost"),
        ('enabled = !v.equalsIgnoreCase("false");\n', True,
         "negated-false string compare must not enable boost"),
        ('enabled = "true".equalsIgnoreCase(v);\n', False,
         "strict true token compare must pass"),
    ):
        victim.write_text(clean + plant)
        r = guard_rc()
        check((r.returncode != 0) == want_fail,
              f"compat guard {label}: rc={r.returncode} {r.stdout}")

print(f"INTEGRATE TEST PASS: {checks} checks")
