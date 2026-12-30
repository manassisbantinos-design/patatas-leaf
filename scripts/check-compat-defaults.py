#!/usr/bin/env python3
"""Static plugin-compat guard (no boot, no network).

Fails if: any integration boost defaults on, any prototype config
defaults on, any boost flag is derived from string presence/truthiness
(quoted "false"/"0"/"off" must never enable a boost; only typed
config.getBoolean(path, false-default) or a strict parse is allowed),
any Bukkit/Paper API reference appears in
prototype/integration/patches/scripts, or a patch touches a path
outside net.minecraft / org.dreeam.leaf. Default-off + zero API
surface is what keeps Essentials/AuthMe/Geyser-class plugins safe.
Run from repo root: python3 scripts/check-compat-defaults.py
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
fail = []


def strip_noncode(text, keep_strings=False):
    """Blank comments, text blocks and string/char literals.

    Config comments legitimately say 'enabled=true is a no-op'; only
    real code assignments must trip the guard. Single pass, same
    scanner as apply-ferrite-nms.py: the old regex chain stripped
    comments before strings, so a '//' or '/*' inside a string
    literal (e.g. a URL) ate the rest of the line/block and hid a
    real `enabled = true;` after it from FORCE_ON. Length and
    newlines preserved.
    """
    out = list(text)
    i, n = 0, len(text)
    while i < n:
        two = text[i:i + 2]
        if two == "//":
            j = text.find("\n", i)
            j = n if j < 0 else j
            out[i:j] = " " * (j - i)
            i = j
        elif two == "/*":
            j = text.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out[i:j] = ["\n" if c == "\n" else " " for c in text[i:j]]
            i = j
        elif text.startswith('"""', i):
            j = text.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out[i:j] = ["\n" if c == "\n" else " " for c in text[i:j]]
            i = j
        elif text[i] in "\"'":
            quote, j = text[i], i + 1
            while j < n and text[j] != quote and text[j] != "\n":
                j += 2 if text[j] == "\\" else 1
            j = min(j + 1, n)
            if not keep_strings:
                out[i:j] = " " * (j - i)
            i = j
        else:
            i += 1
    return "".join(out)


# Any unconditional force-on in real code, not just the declaration:
# a later `enabled = true;` after config load, or set*Enabled(true),
# would silently break the default-off (= stock Leaf) promise. The
# per-policy sub-flags count too: `simulationGovernor = true;` with
# the master switch on in config would arm a policy the user never
# enabled, and `enabled |= true` / `enabled = Boolean.TRUE` are the
# same force-on in other spelling.
_BOOST_FLAGS = (r"(?:enabled|DEFAULT_ENABLED|androidPriorities|"
                r"simulationGovernor|sendThrottle|autosaveStagger|"
                r"thermalShed)")
FORCE_ON = re.compile(
    rf"\b{_BOOST_FLAGS}\s*(?:\|?=|\^=)\s*(?:true|Boolean\.TRUE|!\s*false"
    rf"|!\s*Boolean\.FALSE)\b"
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*\|\|\s*(?:true|Boolean\.TRUE)\b"
    # Setter spelling of the same: setEnabled(cond || true).
    r"|\bset\w*Enabled\s*\([^;]*\|\|\s*(?:true|Boolean\.TRUE)\s*\)"
    # Toggle arms a default-off flag: enabled = !enabled /
    # setEnabled(!enabled) never reads config.
    rf"|\b{_BOOST_FLAGS}\s*=\s*!\s*(?:\w+\.)?{_BOOST_FLAGS}\b"
    rf"|\bset\w*Enabled\s*\(\s*!\s*(?:\w+\.)?{_BOOST_FLAGS}\s*\)"
    # Same force-on with the literal first: enabled = true || cond
    # / setEnabled(true || cond) never reads config either.
    rf"|\b{_BOOST_FLAGS}\s*\|?=\s*(?:true|Boolean\.TRUE)\s*\|\|"
    r"|\bset\w*Enabled\s*\(\s*(?:true|Boolean\.TRUE)\s*\|\|"
    # Boolean.valueOf(true) is the literal in wrapper spelling
    # (the string form valueOf("true") is FORCE_ON_LITERAL_PARSE).
    rf"|\b{_BOOST_FLAGS}\s*\|?=\s*Boolean\.valueOf\s*\(\s*true\s*\)"
    r"|\bset\w*Enabled\s*\(\s*Boolean\.valueOf\s*\(\s*true\s*\)\s*\)"
    # Wrapper unboxing spellings: new Boolean(true) /
    # Boolean.TRUE.booleanValue() never read config either.
    rf"|\b{_BOOST_FLAGS}\s*\|?=\s*(?:new\s+Boolean\s*\(\s*true\s*\)"
    r"|Boolean\.TRUE\.booleanValue\s*\(\s*\))"
    r"|\bset\w*Enabled\s*\(\s*(?:new\s+Boolean\s*\(\s*true\s*\)"
    r"|Boolean\.TRUE\.booleanValue\s*\(\s*\))\s*\)"
    # Ternary with a literal-true branch arms the boost regardless
    # of config: enabled = cond ? true : other / cond ? other : true
    # (the config-reading form is getBoolean(path, false), no ? true).
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*\?\s*true\s*:"
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*:\s*true\s*;"
    r"|\bset\w*Enabled\s*\(\s*(?:true|Boolean\.TRUE|!\s*false"
    r"|!\s*Boolean\.FALSE)\s*\)"
    # Setter ternary: setEnabled(cond ? true : x) / (cond ? x : true)
    # arms regardless of config, same as the flag-assignment form.
    r"|\bset\w*Enabled\s*\([^;]*\?\s*true\s*:"
    r"|\bset\w*Enabled\s*\([^;]*:\s*true\s*\)"
    # Optional fallback: enabled = opt.orElse(true) /
    # setEnabled(opt.orElseGet(() -> true)) defaults on when absent.
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*\.orElse(?:Get)?\s*\("
    r"\s*(?:\(\s*\)\s*->\s*)?true\s*\)"
    r"|\bset\w*Enabled\s*\([^;]*\.orElse(?:Get)?\s*\("
    r"\s*(?:\(\s*\)\s*->\s*)?true\s*\)"
    # Switch expression with a literal-true arm: enabled =
    # switch (x) { case A -> true; default -> cfg; } arms on a
    # branch config never chose. Setter spelling too.
    rf"|\b{_BOOST_FLAGS}\s*=\s*switch\s*\([^)]*\)\s*\{{[^}}]*->\s*true\b"
    r"|\bset\w*Enabled\s*\(\s*switch\s*\([^)]*\)\s*\{[^}]*->\s*true\b"
    # Collection literal containing true: enabled =
    # List.of(true).contains(x) / Arrays.asList(true, x).contains(y)
    # is a force-on dressed as a lookup.
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*(?:List\.of|Arrays\.asList|Set\.of)"
    r"\s*\([^)]*\btrue\b[^)]*\)\s*\.contains\s*\("
    r"|\bset\w*Enabled\s*\(\s*[^;]*(?:List\.of|Arrays\.asList|Set\.of)"
    r"\s*\([^)]*\btrue\b[^)]*\)\s*\.contains\s*\(")
# Literal-true strict parse is still a force-on: Boolean.valueOf("true")
# / parseBoolean("true") never reads config. Checked on RAW text because
# strip_noncode blanks the string literal that proves it; valueOf(someVar)
# / parseBoolean(configString) stay allowed (strict token parse).
FORCE_ON_LITERAL_PARSE = re.compile(
    rf"\b{_BOOST_FLAGS}\s*\|?=\s*Boolean\.(?:valueOf|parseBoolean)"
    r"\s*\(\s*\"(?i:true)\"\s*\)"
    r"|\bset\w*Enabled\s*\(\s*Boolean\.(?:valueOf|parseBoolean)"
    r"\s*\(\s*\"(?i:true)\"\s*\)\s*\)")

# Ambiguous string-boolean coercion: deriving a boost flag from a
# string's presence/non-emptiness (or Boolean.getBoolean, which reads
# a system property, not the config) would turn a quoted
# "false"/"0"/"off" in YAML into an enabled boost. Fail closed:
# boost flags may only come from typed config.getBoolean(path,
# false-default) or a strict token parse (FerriteConfig.parseOrDefault,
# Boolean.parseBoolean: only "true" is true). Checked on stripped
# code, so comments/string mentions do not trip it.
AMBIGUOUS_COERCION = re.compile(
    r"\bBoolean\.getBoolean\s*\("
    # System property / env var is not the config file either: a
    # -Dpatatas.boost=yes or exported env on the phone must not arm
    # a boost the user left default-off in config.
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*(?:System\.getProperty\s*\("
    r"|System\.getenv\s*\()"
    r"|\bset\w*Enabled\s*\([^;]*(?:System\.getProperty\s*\("
    r"|System\.getenv\s*\()"
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*(?:\.isEmpty\s*\(\)|!=\s*null"
    r"|==\s*null|\.getString\s*\()"
    r"|\bset\w*Enabled\s*\([^;]*(?:\.isEmpty\s*\(\)|!=\s*null"
    r"|\.getString\s*\()"
    # getBoolean(path, true): typed read, but the fallback arms the
    # boost when the key is absent -- same default-on in disguise.
    # The allowed form passes the current (false) flag as default.
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*\.getBoolean\s*\([^;]*,\s*true\s*\)"
    r"|\bset\w*Enabled\s*\([^;]*\.getBoolean\s*\([^;]*,\s*true\s*\)"
    # Reflection write to a flag field bypasses every assignment
    # pattern above; no integration/prototype code needs it.
    # Negated config read arms the boost when config says off/absent:
    # enabled = !config.getBoolean(path, false) / !parseBoolean(..).
    rf"|\b{_BOOST_FLAGS}\s*=\s*!\s*[^;]*(?:\.getBoolean\s*\("
    r"|Boolean\.parseBoolean\s*\(|\.parseOrDefault\s*\()"
    r"|\bset\w*Enabled\s*\(\s*!\s*[^;]*(?:\.getBoolean\s*\("
    r"|Boolean\.parseBoolean\s*\(|\.parseOrDefault\s*\()"
    # Inverted comparison is the same negation in other spelling:
    # enabled = config.getBoolean(path, false) == false / != true,
    # setEnabled(parseOrDefault(..) == false) arms when config off.
    rf"|\b{_BOOST_FLAGS}\s*=\s*[^;]*(?:\.getBoolean\s*\("
    r"|Boolean\.parseBoolean\s*\(|\.parseOrDefault\s*\()"
    r"[^;]*(?:==\s*false|!=\s*true)\b"
    r"|\bset\w*Enabled\s*\([^;]*(?:\.getBoolean\s*\("
    r"|Boolean\.parseBoolean\s*\(|\.parseOrDefault\s*\()"
    r"[^;]*(?:==\s*false|!=\s*true)\b"
    r"|\.setBoolean\s*\(|\.setAccessible\s*\(\s*true\s*\)")
# YAML 1.1 truthy spellings (yes/on/1/y/t) or negated-false string
# compare must not arm a boost either: only the typed boolean /
# strict "true" token counts, everything else stays default-off.
# Raw-with-strings text (comments blanked, literals kept).
AMBIGUOUS_TRUTHY = re.compile(
    rf"\b{_BOOST_FLAGS}\s*\|?=\s*[^;]*(?:"
    r"\.equals(?:IgnoreCase)?\s*\(\s*\"(?i:yes|on|1|y|t)\""
    r"|\"(?i:yes|on|1|y|t)\"\s*\.\s*equals(?:IgnoreCase)?\s*\("
    r"|!\s*[^;]*\.equals(?:IgnoreCase)?\s*\(\s*\"(?i:false|no|off|0)\""
    r"|!\s*\"(?i:false|no|off|0)\"\s*\.\s*equals(?:IgnoreCase)?\s*\()"
    r"|\bset\w*Enabled\s*\([^;]*(?:"
    r"\.equals(?:IgnoreCase)?\s*\(\s*\"(?i:yes|on|1|y|t)\""
    r"|\"(?i:yes|on|1|y|t)\"\s*\.\s*equals(?:IgnoreCase)?\s*\()")

integration = sorted((ROOT / "integration").glob("*.java"))
if len(integration) != 10:
    fail.append(f"integration modules: {len(integration)} != 10")
# New config API set (Leaf 26.2+, CI #69): same 10 modules, same
# default-off rules. Optional dir so the fake-tree regression in
# test_integrate_into_leaf.py (old set only) still runs; the real
# repo must carry both sets, checked by name parity below.
integration_new = sorted((ROOT / "integration-new").glob("*.java")) \
    if (ROOT / "integration-new").is_dir() else []
if integration_new and [f.name for f in integration_new] != \
        [f.name for f in integration]:
    fail.append("integration-new module names != integration names")
# Mid config API set (Leaf 26.2, CI #71): same rules again.
integration_mid = sorted((ROOT / "integration-mid").glob("*.java")) \
    if (ROOT / "integration-mid").is_dir() else []
if integration_mid and [f.name for f in integration_mid] != \
        [f.name for f in integration]:
    fail.append("integration-mid module names != integration names")
integration_all = integration + integration_new + integration_mid
for f in integration_all:
    text = f.read_text()
    if "public static boolean enabled = false;" not in text:
        fail.append(f"{f.name}: missing 'enabled = false' default")
    # Java text block opening """ must be followed by a line terminator
    # (CI #70: """text""" same-line = 407 compile errors on 26.2/26.3).
    if re.search(r'\"\"\"(?=[^\s},;)])', text):
        fail.append(f"{f.name}: illegal text block open (missing line terminator)")
    code = strip_noncode(text)
    if FORCE_ON.search(code) or FORCE_ON_LITERAL_PARSE.search(strip_noncode(text, keep_strings=True)):
        fail.append(f"{f.name}: force-on assignment in code")
    if AMBIGUOUS_COERCION.search(code) or AMBIGUOUS_TRUTHY.search(
            strip_noncode(text, keep_strings=True)):
        fail.append(f"{f.name}: ambiguous string-boolean coercion "
                    "for boost flag (use typed getBoolean/strict parse)")

proto_main = ROOT / "prototype/src/main"
defaults = [p for p in proto_main.rglob("*.java")
            if "DEFAULT_ENABLED = false" in p.read_text()]
# 8/9: ThreadTweak has no such constant (pure sizing logic,
# default comes from integration/ThreadTweak.java = false).
if len(defaults) < 8:
    fail.append(f"prototype DEFAULT_ENABLED=false files: {len(defaults)} < 8")
for p in proto_main.rglob("*.java"):
    raw = p.read_text()
    code = strip_noncode(raw)
    if FORCE_ON.search(code) or FORCE_ON_LITERAL_PARSE.search(strip_noncode(raw, keep_strings=True)):
        fail.append(f"{p.relative_to(ROOT)}: force-on assignment in code")
    if AMBIGUOUS_COERCION.search(code) or AMBIGUOUS_TRUTHY.search(
            strip_noncode(raw, keep_strings=True)):
        fail.append(f"{p.relative_to(ROOT)}: ambiguous string-boolean "
                    "coercion for boost flag")

# Regression guard (2026-12-29): every prototype package and every
# integration module must be listed in integrate-into-leaf.sh, or it
# silently never reaches the jar (the chunk package was missing).
integrate = (ROOT / "scripts/integrate-into-leaf.sh").read_text()
for name, listed in (("PACKAGES", [d.name for d in proto_main.rglob("*")
                                   if d.is_dir() and d.parent.name == "leaf"]),
                     ("MODULES", [f.stem for f in integration])):
    m = re.search(rf"^{name}=\(([^)]*)\)", integrate, flags=re.M)
    have = set(m.group(1).split()) if m else set()
    for item in sorted(set(listed) - have):
        fail.append(f"integrate-into-leaf.sh {name} missing: {item}")
    for item in sorted(have - set(listed)):
        fail.append(f"integrate-into-leaf.sh {name} stale entry: {item}")

api = re.compile(r"org\.bukkit|io\.papermc|leaf-api|paper-api")
for area in ("prototype", "integration", "integration-new",
             "integration-mid", "patches", "scripts"):
    for p in (ROOT / area).rglob("*"):
        if p.is_file() and p.suffix in (".java", ".patch", ".py", ".sh", ".txt"):
            if p.name == Path(__file__).name:
                continue
            text = p.read_text(errors="ignore")
            if area == "integration-mid":
                # Leaf 26.2 ConfigModule.onLoaded(YamlConfiguration)
                # signature forces this one type; it is Leaf's config
                # plumbing, not plugin API surface. Nothing else allowed.
                text = text.replace(
                    "org.bukkit.configuration.file.YamlConfiguration", "")
            if api.search(text):
                fail.append(f"{p.relative_to(ROOT)}: Bukkit/Paper API reference")

for patch in sorted((ROOT / "patches").glob("*.patch")):
    for line in patch.read_text(errors="ignore").splitlines():
        # Both sides: a deletion has +++ /dev/null, so checking only
        # +++ would let a patch delete an API file unseen.
        if line.startswith(("+++ b/", "--- a/")):
            target = line[6:]
            if "net/minecraft/" not in target and "org/dreeam/leaf/" not in target:
                fail.append(f"{patch.name}: patch target outside NMS/Leaf: {target}")

if fail:
    print("COMPAT GUARD FAIL")
    for item in fail:
        print(" -", item)
    sys.exit(1)
print(f"COMPAT GUARD PASS: {len(integration_all)} integration default-off "
      f"({len(integration)} old-API + {len(integration_mid)} mid-API + "
      f"{len(integration_new)} new-API), "
      f"{len(defaults)} prototype DEFAULT_ENABLED=false, "
      "0 Bukkit/Paper API refs, patch targets NMS/Leaf only")
