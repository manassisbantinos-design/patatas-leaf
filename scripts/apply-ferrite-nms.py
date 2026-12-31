#!/usr/bin/env python3
"""Apply the Ferrite FastMap NMS hook to GENERATED Leaf sources in CI.

Run AFTER `./gradlew applyAllPatches` (and integrate-into-leaf.sh),
BEFORE createPaperclipJar:

    python3 ../scripts/apply-ferrite-nms.py . [--check]

Why a script instead of a static patch: patches/0001 context lines are
placeholders; the real context only exists in paperweight-generated
sources. This script anchor-edits those sources, so CI either
  (a) applies cleanly and builds a paperclip with the hook inside, or
  (b) fails loud and writes ferrite-nms-context.txt with the exact
      generated method bodies, which is the context-regen input for
      turning this into leaf-server/minecraft-patches/features/
      0315-Ferrite-FastMap.patch (next free number after 0314):
      commit the edit inside Leaf-Server, ./gradlew rebuildPatches,
      upload/commit the generated 0315 patch. See FERRITE-NMS-CI.md.

Idempotent: marker "PatatasLeaf - Ferrite FastMap" short-circuits.
Flag-gated at runtime: construction only when
-Dpatatas.ferrite-fastmap=true (FastMapHooks.constructionEnabled);
default off = vanilla neighbours, patatasFastMap stays null.
"""
import pathlib
import re
import sys

MARKER = "PatatasLeaf - Ferrite FastMap"
STATE = "net/minecraft/world/level/block/state"
CANDIDATE_ROOTS = [
    "Leaf-Server/src/main/java",
    "leaf-server/src/minecraft/java",
    "leaf-server/src/main/java",
    "paper-server/src/minecraft/java",
    "paper-server/src/main/java",
]


def find_sources(leaf: pathlib.Path):
    for root in CANDIDATE_ROOTS:
        holder = leaf / root / STATE / "StateHolder.java"
        definition = leaf / root / STATE / "StateDefinition.java"
        if holder.is_file() and definition.is_file():
            return holder, definition
    # Fallback: any generated copy, never the patch files themselves.
    holders = [p for p in leaf.rglob("StateHolder.java")
               if "minecraft-patches" not in p.parts]
    for holder in holders:
        definition = holder.with_name("StateDefinition.java")
        if definition.is_file():
            return holder, definition
    return None, None


def method_span(src: str, name: str):
    """(start, end) char span of the method body braces, or None.

    Matches the DECLARATION (modifiers + return type at line start),
    not call sites, which may appear earlier in the file.
    """
    patterns = [
        r"(?m)^[ \t]*(?:private|protected|public|static|final|abstract|\s)+"
        r"[\w<>\[\], ?.]+?\b" + re.escape(name) + r"\s*\(",
        r"(?m)^[ \t]*[\w<>\[\], ?.]+?\b" + re.escape(name) + r"\s*\(",
    ]
    brace = -1
    for pattern in patterns:
        for m in re.finditer(pattern, src):
            # A call site at line start (patatasInitFastMap(x);)
            # matches the declaration shape; it is not one if a
            # ';' ends the statement before any body '{' after the
            # closing paren. Without this, the span was the NEXT
            # method's body and scoped verify checked the wrong code.
            depth = 0
            close = -1
            for i in range(m.end() - 1, len(src)):
                if src[i] == "(":
                    depth += 1
                elif src[i] == ")":
                    depth -= 1
                    if depth == 0:
                        close = i
                        break
            if close < 0:
                continue
            brace = src.find("{", close)
            semi = src.find(";", close)
            if brace >= 0 and (semi < 0 or brace < semi):
                break
            brace = -1
        if brace >= 0:
            break
    if brace < 0:
        return None
    depth = 0
    for i in range(brace, len(src)):
        if src[i] == "{":
            depth += 1
        elif src[i] == "}":
            depth -= 1
            if depth == 0:
                return brace, i + 1
    return None


class Drift(Exception):
    pass


def sub_once(src, pattern, repl, what, flags=0):
    out, n = re.subn(pattern, repl, src, count=1, flags=flags)
    if n != 1:
        raise Drift(f"anchor not found exactly once: {what} /{pattern}/")
    return out


def strip_noncode(src: str) -> str:
    """Blank comments and string/char literal contents, same length.

    Substring verify on raw text passes when the hook is commented
    out (every fragment survives verbatim after // or inside /* */)
    or quoted in a string: idempotent rc 0 over dead code, e.g.
    lookup commented -> falls through to cleared neighbours, setter
    commented -> null FastMap. Length/newlines preserved so spans
    and multi-line fragments still line up.
    """
    out = list(src)
    i, n = 0, len(src)
    while i < n:
        two = src[i:i + 2]
        if two == "//":
            j = src.find("\n", i)
            j = n if j < 0 else j
            out[i:j] = " " * (j - i)
            i = j
        elif two == "/*":
            j = src.find("*/", i + 2)
            j = n if j < 0 else j + 2
            out[i:j] = ["\n" if c == "\n" else " " for c in src[i:j]]
            i = j
        elif src.startswith('"""', i):
            j = src.find('"""', i + 3)
            j = n if j < 0 else j + 3
            out[i:j] = ["\n" if c == "\n" else " " for c in src[i:j]]
            i = j
        elif src[i] in "\"'":
            quote, j = src[i], i + 1
            while j < n and src[j] != quote and src[j] != "\n":
                j += 2 if src[j] == "\\" else 1
            j = min(j + 1, n)
            out[i:j] = " " * (j - i)
            i = j
        else:
            i += 1
    return "".join(out)


def verify_applied(src: str, fragments, what: str) -> None:
    """Marker present != fully applied.

    A partially edited generated source (interrupted write, stale CI
    cache, or an older script version whose marker this version also
    recognises) would otherwise short-circuit as "idempotent" and
    ship a jar with half the hook: e.g. neighbours skipped/cleared
    but no FastMap branch in setValueInternal -> NPE in game, or
    StateDefinition wired but StateHolder fields missing -> compile
    error far from the cause. Fail loud (Drift -> context dump)
    instead of silently succeeding.
    """
    code = strip_noncode(src)
    missing = [f for f in fragments if f not in code]
    if missing:
        raise Drift(
            f"{what}: marker present but hook incomplete, missing "
            f"{missing}; restore generated sources (applyAllPatches) "
            f"and rerun")


def verify_in_method(src: str, method: str, fragments, what: str) -> None:
    """verify_applied, but fragments must sit inside `method`'s body.

    File-wide substring presence is not wiring: both
    patatasInitFastMap calls duplicated in the multi-property path
    (single-property unwired) satisfied the old count==2 check, and
    the multi path still logs 'engaged', so ferrite-ab.sh would mark
    a half-wired ON run valid. Same for a lookup branch that drifted
    out of setValueInternal. Missing method = Drift, never a pass.
    """
    src = strip_noncode(src)
    span = method_span(src, method)
    if not span:
        raise Drift(f"{what}: marker present but {method} not found; "
                    "restore generated sources (applyAllPatches) and rerun")
    verify_applied(src[span[0]:span[1]], fragments,
                   f"{what}.{method}")


def verify_reachable(src: str, methods, what: str) -> None:
    """Hook fragments present as live code can still be unreachable.

    An extra unconditional `return ...;` before the hook (lookup,
    neighbour-skip, patatasInitFastMap call, initialize) leaves
    every fragment and per-method count intact, so substring
    verify passed it as idempotent while the hook never runs --
    or javac rejects the unreachable code far from the cause.
    Flag only shapes that cannot occur in compilable generated
    code, so no false positives on legit vanilla guards:
      - a block-level return (preceded by '{', ';' or '}') with
        more code before its block's closing '}' (unreachable
        statement, JLS compile error; case/default excluded);
      - `if (true) return` / `if (true) { return`, which compiles
        (conditional) but silently kills everything after it.
    A semantic conditional early return (e.g. a null guard) is
    indistinguishable from a legit vanilla guard without the
    generated context and is deliberately not flagged.
    """
    code = strip_noncode(src)
    for method in methods:
        span = method_span(code, method)
        if not span:
            raise Drift(f"{what}: marker present but {method} not found; "
                        "restore generated sources (applyAllPatches) and rerun")
        body = code[span[0]:span[1]]
        if re.search(r"\bif\s*\(\s*true\s*\)\s*(?:\{\s*)?return\b", body):
            raise Drift(
                f"{what}.{method}: if (true) early return makes the "
                "hook unreachable; restore generated sources "
                "(applyAllPatches) and rerun")
        for m in re.finditer(r"\breturn\b[^;{}]*;", body):
            i = m.start() - 1
            while i >= 0 and body[i].isspace():
                i -= 1
            if i < 0 or body[i] not in "{;}":
                continue  # conditional: if/else/for/while body, case
            j = m.end()
            while j < len(body) and body[j].isspace():
                j += 1
            if j < len(body) and body[j] != "}" and not re.match(
                    r"(?:case|default)\b", body[j:]):
                raise Drift(
                    f"{what}.{method}: unreachable code after "
                    "unconditional return, hook may never run; "
                    "restore generated sources (applyAllPatches) "
                    "and rerun")


_INDEX_EXPR = r"(?:[^\[\];{}]|\[[^\]]*\])+?"
_RETURN_2D = re.compile(
    r"return\s+(?:\(\w+\)\s*)?(?:this\.)?(\w+)\s*"
    r"\[(" + _INDEX_EXPR + r")\]\s*\[(" + _INDEX_EXPR + r")\]\s*;")
# 1.21.x shape (CI #71, all six legs): neighbours is a
# Map<Property<?>, S[]>, lookup is field.get(property)[internalIndex].
# No property index exists in that shape, so the FastMap branch scans
# patatasPropertyKeys() for the property identity (same key order the
# builder used) and only then calls neighbour(index, p, valueIndex).
_RETURN_MAP = re.compile(
    r"return\s+(?:\(\w+\)\s*)?(?:this\.)?(\w+)\.get\(\s*(\w+)\s*\)\s*"
    r"\[(" + _INDEX_EXPR + r")\]\s*;")


def _norm_expr(expr):
    return " ".join(expr.split())


def _holder_branch(code):
    """Extract (field, idx1, idx2) from an applied FastMap branch.

    Field/index names vary by MC version (CI #68: 1.21.x drifted
    from neighbors[propertyIndex][valueIndex]); consistency between
    branch, vanilla fallback and clear body is what is pinned.
    CI #69: every 1.21.x leg found 0 plain-identifier returns, so
    index expressions (e.g. property.getInternalIndex(value)),
    a cast, or a missing this. are all accepted; the branch and
    the fallback must carry the SAME expressions, so exactly one
    of them evaluates per call (no double side effect).
    """
    span = method_span(code, "setValueInternal")
    body = code[span[0]:span[1]] if span else ""
    m = re.search(
        r"if \(this\.patatasFastMap != null\) \{\s*"
        r"return this\.patatasFastMap\.neighbour"
        r"\(this\.patatasIndex,\s*(" + _INDEX_EXPR + r"),\s*("
        + _INDEX_EXPR + r")\);\s*\}\s*"
        r"(return\s+(?:\(\w+\)\s*)?(?:this\.)?\w+\s*"
        r"\[(?:" + _INDEX_EXPR + r")\]\s*\[(?:"
        + _INDEX_EXPR + r")\]\s*;)", body)
    if m:
        fb = _RETURN_2D.search(m.group(3))
        if not fb:
            return None
        if (_norm_expr(m.group(1)) != _norm_expr(fb.group(2))
                or _norm_expr(m.group(2)) != _norm_expr(fb.group(3))):
            return None
        return fb.group(1), _norm_expr(fb.group(2)), _norm_expr(fb.group(3))
    # Map shape (1.21.x): branch scans keys for the property, then
    # neighbour(index, patatasP, <idx>); fallback field.get(prop)[idx]
    # must carry the same property name and index expression.
    m = re.search(
        r"if \(this\.patatasFastMap != null\) \{\s*"
        r"net\.minecraft\.world\.level\.block\.state\.properties"
        r"\.Property<\?>\s*\[\] patatasKeys = this\.patatasPropertyKeys\(\);\s*"
        r"for \(int patatasP = 0; patatasP < patatasKeys\.length; "
        r"patatasP\+\+\) \{\s*"
        r"if \(patatasKeys\[patatasP\] == (\w+)\) \{\s*"
        r"return this\.patatasFastMap\.neighbour"
        r"\(this\.patatasIndex, patatasP,\s*(" + _INDEX_EXPR + r")\);\s*"
        r"\}\s*\}\s*"
        r"throw new IllegalArgumentException\([^;]*\);\s*\}\s*"
        r"(return\s+(?:\(\w+\)\s*)?(?:this\.)?\w+\.get\(\s*\w+\s*\)\s*"
        r"\[(?:" + _INDEX_EXPR + r")\]\s*;)", body)
    if not m:
        return None
    fb = _RETURN_MAP.search(m.group(3))
    if not fb:
        return None
    if (m.group(1) != fb.group(2)
            or _norm_expr(m.group(2)) != _norm_expr(fb.group(3))):
        return None
    return fb.group(1), fb.group(2), _norm_expr(fb.group(3))


def edit_holder(src: str) -> str:
    if MARKER in src:
        code = strip_noncode(src)
        branch = _holder_branch(code)
        if not branch:
            raise Drift(
                "StateHolder: marker present but hook incomplete, "
                "FastMap branch/fallback missing or inconsistent in "
                "setValueInternal; restore generated sources "
                "(applyAllPatches) and rerun")
        field = branch[0]
        verify_applied(src, [
            "public org.dreeam.leaf.ferrite.FastMap<S> patatasFastMap;",
            "public int patatasIndex = -1;",
        ], "StateHolder")
        # Neighbour-init skip gate, only where an init method exists
        # (1.21.x map shape may populate neighbours without one; then
        # patatasClearNeighbors in the setter is the retention saving).
        init_method = next(
            (name for name in ("initializeNeighbors",
                               "initializeNeighbours")
             if method_span(code, name)), None)
        if init_method:
            verify_in_method(src, init_method, [
                "if (org.dreeam.leaf.ferrite.FastMapHooks"
                ".constructionEnabled()\n"
                "                && !this.isSingletonState()) {\n"
                "            return;",
            ], "StateHolder")
        # Accessor bodies scoped: file-wide fragments passed with
        # each body moved to a dead method -- keys=null (NPE
        # flag-ON) or neighbours never cleared (RAM saving lost).
        # Keys field name varies by version; clear must null the
        # same field the fallback reads.
        for method, pattern in [
                ("patatasPropertyKeys",
                 r"return this\.\w+(?:\.keySet\(\)\.toArray"
                 r"\(new [^;]+\))?;"),
                ("patatasClearNeighbors",
                 rf"this\.{field} = null;")]:
            span = method_span(code, method)
            body = code[span[0]:span[1]] if span else ""
            if not re.search(pattern, body):
                raise Drift(
                    f"StateHolder.{method}: marker present but hook "
                    f"incomplete, {pattern!r} not in body; restore "
                    "generated sources (applyAllPatches) and rerun")
        verify_reachable(
            src, ["setValueInternal", "patatasPropertyKeys",
                  "patatasClearNeighbors"]
            + ([init_method] if init_method else []), "StateHolder")
        return src
    # Detect neighbour table field + index expressions from the
    # vanilla return inside setValueInternal (names/shapes vary by
    # MC version, CI #69 all 1.21.x). Expression indices are safe:
    # branch and fallback are mutually exclusive returns, so each
    # expression evaluates at most once per call.
    span = method_span(src, "setValueInternal")
    if not span:
        raise Drift("setValueInternal method not found")
    body = src[span[0]:span[1]]
    hits = list(_RETURN_2D.finditer(body))
    map_hits = list(_RETURN_MAP.finditer(body))
    if len(hits) == 1 and not map_hits:
        shape = "2d"
        field = hits[0].group(1)
        idx1 = _norm_expr(hits[0].group(2))
        idx2 = _norm_expr(hits[0].group(3))
    elif len(map_hits) == 1 and not hits:
        # 1.21.x: neighbours Map<Property<?>, S[]> (CI #71).
        shape = "map"
        field = map_hits[0].group(1)
        idx1 = map_hits[0].group(2)  # property parameter name
        idx2 = _norm_expr(map_hits[0].group(3))
    else:
        raise Drift(
            "setValueInternal neighbours return: expected exactly "
            "one return <field>[<i>][<j>]; or <field>.get(<prop>)"
            f"[<j>];, found {len(hits)} 2d / {len(map_hits)} map")
    km = re.search(r"Property<\?>\[\]\s+(\w+)\s*;", src)
    if km:
        keys_expr = f"this.{km.group(1)}"
    else:
        # No Property[] field (1.21.x): keys are the values map key
        # set, insertion order = property definition order, the same
        # order on every call and in the builder.
        vm = re.search(
            r"(?:ImmutableMap|Map)<Property<\?>,[^;=]*?>\s+(\w+)\s*;",
            src)
        if not vm and shape == "2d":
            # 26.x 2d shape carries a propertyKeys field the regex
            # above may miss if declared with other modifiers; a
            # wrong guess fails compile loud in CI, never silently.
            keys_expr = "this.propertyKeys"
        elif not vm:
            raise Drift(
                "StateHolder: no Property<?>[] field and no "
                "Map<Property<?>, ...> values field for "
                "patatasPropertyKeys()")
        if vm:
            keys_expr = (f"this.{vm.group(1)}.keySet().toArray("
                         "new net.minecraft.world.level.block.state"
                         ".properties.Property<?>[0])")
    # 1. Fields + package-private accessors after the owner field.
    src = sub_once(
        src, r"(?m)^(\s*(?:protected|private|public)?\s*final O owner;\n)",
        r"""\1
    // PatatasLeaf - Ferrite FastMap: shared per-block map + own index.
    // null/-1 = vanilla neighbours (flag off / singleton).
    public org.dreeam.leaf.ferrite.FastMap<S> patatasFastMap;
    public int patatasIndex = -1;

    net.minecraft.world.level.block.state.properties.Property<?>[] patatasPropertyKeys() {
        return KEYS_EXPR;
    }

    void patatasClearNeighbors() {
        this.NEIGHBOUR_FIELD = null;
    }
    // PatatasLeaf end
""".replace("KEYS_EXPR", keys_expr)
   .replace("NEIGHBOUR_FIELD", field),
        "StateHolder owner field")
    # 2. Neighbour lookup: FastMap when wired, vanilla otherwise.
    # Re-find span: accessor insertion shifted offsets, and the
    # clear body now also contains this.<field> (not a return).
    span = method_span(src, "setValueInternal")
    body = src[span[0]:span[1]]
    m = (_RETURN_2D if shape == "2d" else _RETURN_MAP).search(body)
    if shape == "2d":
        branch = (
            f"                return this.patatasFastMap.neighbour"
            f"(this.patatasIndex, {idx1}, {idx2});\n")
    else:
        branch = (
            "                net.minecraft.world.level.block.state"
            ".properties.Property<?>[] patatasKeys = "
            "this.patatasPropertyKeys();\n"
            "                for (int patatasP = 0; "
            "patatasP < patatasKeys.length; patatasP++) {\n"
            f"                    if (patatasKeys[patatasP] == {idx1}) {{\n"
            "                        return this.patatasFastMap"
            f".neighbour(this.patatasIndex, patatasP, {idx2});\n"
            "                    }\n"
            "                }\n"
            "                throw new IllegalArgumentException("
            "\"PatatasLeaf FastMap: unknown property \" + "
            f"{idx1});\n")
    replacement = (
        "// PatatasLeaf - Ferrite FastMap\n"
        "            if (this.patatasFastMap != null) {\n"
        + branch +
        "            }\n"
        f"            {m.group(0)}\n"
        "            // PatatasLeaf end")
    body = body[:m.start()] + replacement + body[m.end():]
    src = src[:span[0]] + body + src[span[1]:]
    # 3. Skip neighbour-table retention when FastMap will be wired by
    #    StateDefinition (that skip is the RAM saving). Singleton and
    #    flag-off keep vanilla behaviour exactly.
    span = next(
        (s for s in (method_span(src, "initializeNeighbors"),
                     method_span(src, "initializeNeighbours")) if s),
        None)
    if not span:
        # No init method in this shape: neighbours were populated
        # before create*States returned (or are retained); the
        # setter's patatasClearNeighbors() still drops retention
        # flag-ON, and the branch never reads the map flag-ON.
        return src
    brace = span[0]
    inject = """
        // PatatasLeaf - Ferrite FastMap: skip neighbour table retention
        if (org.dreeam.leaf.ferrite.FastMapHooks.constructionEnabled()
                && !this.isSingletonState()) {
            return;
        }
        // PatatasLeaf end"""
    return src[:brace + 1] + inject + src[brace + 1:]

HELPER = """
    // PatatasLeaf - Ferrite FastMap
    // Called with the finished state collection from
    // createMultiPropertyStates / createSinglePropertyStates
    // (FerriteCore 26.1 mixin points). propertyKeys order =
    // propertyIndex order in StateHolder.setValueInternal; the
    // FastMap builder rejects duplicate/missing slots at boot, so a
    // wrong order/index mapping fails loud, never silently in game.
    private static <O, S extends StateHolder<O, S>> void patatasInitFastMap(
            java.util.Collection<S> states) {
        if (!org.dreeam.leaf.ferrite.FastMapHooks.constructionEnabled()
                || states.isEmpty()) {
            return; // vanilla neighbours already populated
        }
        S some = states.iterator().next();
        net.minecraft.world.level.block.state.properties.Property<?>[] keys =
            some.patatasPropertyKeys();
        if (keys.length == 0) {
            return; // singleton: vanilla neighbours, never looked up
        }
        int[] sizes = new int[keys.length];
        for (int p = 0; p < keys.length; p++) {
            sizes[p] = keys[p].getPossibleValues().size();
        }
        org.dreeam.leaf.ferrite.FastMapHooks.initialize(states, sizes,
            (state, p) -> patatasValueIndex(state, keys[p]),
            (state, map, index) -> {
                state.patatasFastMap = map;
                state.patatasIndex = index;
                state.patatasClearNeighbors();
            });
    }

    @SuppressWarnings("unchecked")
    private static <O, S extends StateHolder<O, S>, T extends Comparable<T>>
    int patatasValueIndex(
            S state,
            net.minecraft.world.level.block.state.properties.Property<?> property) {
        net.minecraft.world.level.block.state.properties.Property<T> prop =
            (net.minecraft.world.level.block.state.properties.Property<T>) property;
        return prop.getInternalIndex(state.getValue(prop));
    }
    // PatatasLeaf end
"""


EMPTY_EXPRS = {"null", "ImmutableList.of()", "List.of()",
               "Collections.emptyList()", "Collections.emptySet()",
               "new ArrayList<>()", "new ArrayList()"}


def verify_creation_path(src, method):
    """Scoped check of one creation path's temp/init/return order.

    The temp's exact vanilla expression varies by MC version /
    decompiler formatting (CI #67: all 9 versions drifted from the
    assumed `ImmutableList.copyOf(states.values())` shape), so the
    expression itself is not pinned; what is pinned is that it is
    not an empty/null literal, init runs on it, and it is what the
    method returns, in that order, inside this method.
    """
    code = strip_noncode(src)
    span = method_span(code, method)
    if not span:
        raise Drift(f"StateDefinition: marker present but {method} "
                    "not found; restore generated sources "
                    "(applyAllPatches) and rerun")
    body = code[span[0]:span[1]]
    m = re.search(r"var patatasStates = ([^;]+);", body)
    expr = " ".join(m.group(1).split()) if m else ""
    init_at = body.find("patatasInitFastMap(patatasStates);")
    ret_at = body.find("return patatasStates;")
    if (not m or expr in EMPTY_EXPRS or init_at < m.end()
            or ret_at < init_at):
        raise Drift(
            f"StateDefinition.{method}: marker present but hook "
            f"incomplete, temp expr {expr!r} / init / return order "
            "broken; restore generated sources (applyAllPatches) "
            "and rerun")


def hook_return(src, method, return_pattern, what):
    """Insert patatasInitFastMap(...) before a return inside `method`.

    The return expression is captured and re-emitted via a temp so the
    exact vanilla expression (states.values() copy / builder.build())
    is preserved whatever its precise shape. Exact anchor first; if
    the decompiler formatted it differently (CI #67, all 9 MC
    versions), fall back to the method's LAST return statement --
    semantically the finished state collection -- preserving its
    expression verbatim (whitespace-normalised). An empty/null last
    return is drift, never hooked.
    """
    span = method_span(src, method)
    if not span:
        raise Drift(f"{method} method not found")
    body = src[span[0]:span[1]]
    m = re.search(return_pattern, body)
    if m:
        indent, expr = m.group(1), m.group(2)
    else:
        returns = list(re.finditer(
            r"(?m)^([ \t]*)return[ \t]+([^;{}]+);", body))
        if not returns:
            raise Drift(f"{what}: return anchor not found in {method}")
        m = returns[-1]
        indent = m.group(1)
        expr = " ".join(m.group(2).split())
        if expr in EMPTY_EXPRS:
            raise Drift(f"{what}: last return in {method} is "
                        f"{expr!r}, not a state collection")
    replacement = (
        f"{indent}// PatatasLeaf - Ferrite FastMap\n"
        f"{indent}var patatasStates = {expr};\n"
        f"{indent}patatasInitFastMap(patatasStates);\n"
        f"{indent}return patatasStates;\n"
        f"{indent}// PatatasLeaf end"
    )
    body = body[:m.start()] + replacement + body[m.end():]
    return src[:span[0]] + body + src[span[1]:]


def _states_field(src):
    """Field holding the finished state list, or None.

    1.21.x StateDefinition builds states in its constructor (no
    createMulti/SinglePropertyStates, CI #72 all six legs), so the
    hook is constructor-tail on this field."""
    m = re.search(
        r"(?:ImmutableList|List|Collection)<S>\s+(\w+)\s*(?:=|;)", src)
    return m.group(1) if m else None


def _constructor_span(src):
    return method_span(src, "StateDefinition")


def edit_definition(src: str) -> str:
    if MARKER in src:
        verify_applied(src, [
            "void patatasInitFastMap(",
            "int patatasValueIndex(",
            # Negated gate, exact: without '!' the helper wires
            # FastMap flag-OFF (noteEngagement stays silent off, so
            # ferrite-ab.sh marks an on-wired OFF run valid = invalid
            # A/B) and returns early flag-ON over skipped neighbours.
            # Gate contiguous with its return: separate fragments
            # passed a gate whose block was emptied, with the
            # '|| states.isEmpty()) { return;' fragment carried by
            # a second post-initialize condition -- flag-OFF still
            # wires FastMap (same silent invalid A/B as negation).
            # Keys test likewise contiguous with its return below.
            "if (!org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()\n"
            "                || states.isEmpty()) {\n"
            "            return;",
            # Keys assignment contiguous with its call, exact: a
            # bare-call fragment passed keys=new Property<?>[0]
            # with the real keys discarded -- helper takes the
            # singleton early-return, FastMap never wired, yet
            # neighbours were skipped flag-ON (null-table NPE).
            "net.minecraft.world.level.block.state.properties"
            ".Property<?>[] keys =\n"
            "            some.patatasPropertyKeys();",
            "if (keys.length == 0) {\n            return;",
            "sizes[p] = keys[p].getPossibleValues().size();",
            "org.dreeam.leaf.ferrite.FastMapHooks.initialize(states, sizes,",
            "(state, p) -> patatasValueIndex(state, keys[p])",
            "return prop.getInternalIndex(state.getValue(prop));",
            # Setter body: neighbours are skipped/cleared, so a
            # stripped assignment = null FastMap -> NPE on with().
            "state.patatasFastMap = map;",
            "state.patatasIndex = index;",
            "state.patatasClearNeighbors();",
        ], "StateDefinition")
        # Both creation paths must call the helper, one call scoped
        # inside EACH method; one missing call = that path's states
        # keep skipped neighbours + null FastMap, while the other
        # path still logs 'engaged'. A file-wide count==2 passed
        # with both calls duplicated in the multi-property path.
        code = strip_noncode(src)
        create_methods = [m for m in ("createMultiPropertyStates",
                                      "createSinglePropertyStates")
                          if method_span(code, m)]
        if len(create_methods) == 1:
            raise Drift(
                "StateDefinition: marker present but only one of "
                "createMulti/SinglePropertyStates exists; restore "
                "generated sources (applyAllPatches) and rerun")
        for method in create_methods:
            span = method_span(code, method)
            calls = code[span[0]:span[1]].count(
                "patatasInitFastMap(patatasStates);")
            if calls != 1:
                raise Drift(
                    f"StateDefinition: marker present but expected 1 "
                    f"patatasInitFastMap(patatasStates); call inside "
                    f"{method}, found {calls}; restore generated "
                    "sources (applyAllPatches) and rerun")
        if not create_methods:
            # Constructor-tail shape (1.21.x): exactly one init call
            # on the states field inside the constructor.
            field = _states_field(code)
            span = _constructor_span(code)
            calls = (code[span[0]:span[1]].count(
                f"patatasInitFastMap(this.{field});")
                if span and field else 0)
            if calls != 1:
                raise Drift(
                    "StateDefinition: marker present but expected 1 "
                    f"patatasInitFastMap(this.{field}); call inside "
                    f"constructor, found {calls}; restore generated "
                    "sources (applyAllPatches) and rerun")
        # The temp must hold the exact vanilla collection and be
        # what the method returns, scoped per creation path: an
        # emptied assignment (ImmutableList.of()) makes init a
        # no-op and returns no states, and 'return null;' after
        # init still logs 'engaged' before the caller NPEs. Both
        # kept every fragment and the call count, and file-wide
        # 'return patatasStates;' survives in the other path.
        # Creation-path order check runs after verify_reachable
        # below, so an early return before init reports as
        # unreachable (its root cause), not just order-broken.
        # Helper body scoped: file-wide presence passed with the
        # setter lambda emptied and its assignments moved to a dead
        # method (initialize still logs 'engaged', neighbours stay
        # skipped, patatasFastMap null -> NPE on first with()).
        # Assignments using state/map/index only compile inside the
        # lambda, so scoping them to patatasInitFastMap suffices.
        verify_in_method(src, "patatasInitFastMap", [
            "if (!org.dreeam.leaf.ferrite.FastMapHooks"
            ".constructionEnabled()\n"
            "                || states.isEmpty()) {\n"
            "            return;",
            "net.minecraft.world.level.block.state.properties"
            ".Property<?>[] keys =\n"
            "            some.patatasPropertyKeys();",
            "if (keys.length == 0) {\n            return;",
            "sizes[p] = keys[p].getPossibleValues().size();",
            "org.dreeam.leaf.ferrite.FastMapHooks.initialize(states, sizes,",
            "(state, p) -> patatasValueIndex(state, keys[p])",
            "state.patatasFastMap = map;",
            "state.patatasIndex = index;",
            "state.patatasClearNeighbors();",
        ], "StateDefinition")
        # Gate must precede initialize inside the helper:
        # FastMapHooks.initialize does not gate itself (only
        # noteEngagement does), so a gate moved after the call
        # wires FastMap flag-OFF with no log = silently invalid A/B.
        code = strip_noncode(src)
        span = method_span(code, "patatasInitFastMap")
        body = code[span[0]:span[1]] if span else ""
        gate_at = body.find("if (!org.dreeam.leaf.ferrite.FastMapHooks"
                            ".constructionEnabled()")
        init_at = body.find("org.dreeam.leaf.ferrite.FastMapHooks"
                            ".initialize(states, sizes,")
        if gate_at < 0 or init_at < 0 or gate_at > init_at:
            raise Drift(
                "StateDefinition.patatasInitFastMap: marker present "
                "but hook incomplete, construction gate does not "
                "precede FastMapHooks.initialize; restore generated "
                "sources (applyAllPatches) and rerun")
        verify_reachable(
            src, create_methods
            + (["StateDefinition"] if not create_methods else [])
            + ["patatasInitFastMap", "patatasValueIndex"],
            "StateDefinition")
        for method in create_methods:
            verify_creation_path(src, method)
        return src
    if not method_span(src, "createMultiPropertyStates") \
            and not method_span(src, "createSinglePropertyStates"):
        # 1.21.x: states built in constructor, no create* methods
        # (CI #72). Hook constructor tail on the states field;
        # neighbours already populated by then, setter clears them.
        field = _states_field(src)
        span = _constructor_span(src)
        if not field or not span:
            raise Drift(
                "StateDefinition: no create*States methods and no "
                f"constructor/states-field anchor (field={field}, "
                f"constructor={'found' if span else 'missing'})")
        inject = ("\n        // PatatasLeaf - Ferrite FastMap\n"
                  f"        patatasInitFastMap(this.{field});\n"
                  "        // PatatasLeaf end\n    ")
        src = src[:span[1] - 1] + inject + src[span[1] - 1:]
        idx = src.rstrip().rfind("}")
        if idx < 0:
            raise Drift("StateDefinition closing brace not found")
        return src[:idx] + HELPER + src[idx:]
    # Multi-property: return ImmutableList.copyOf(states.values());
    src = hook_return(
        src, "createMultiPropertyStates",
        r"(?m)^([ \t]*)return (ImmutableList\.copyOf\(states\.values\(\)\));",
        "multi-property states return")
    # Single-property: return builder.build();
    src = hook_return(
        src, "createSinglePropertyStates",
        r"(?m)^([ \t]*)return (builder\.build\(\));",
        "single-property states return")
    # Helper before the class's final closing brace.
    idx = src.rstrip().rfind("}")
    if idx < 0:
        raise Drift("StateDefinition closing brace not found")
    return src[:idx] + HELPER + src[idx:]


def dump_context(holder, definition, leaf):
    out = leaf / "ferrite-nms-context.txt"
    lines = ["Ferrite NMS anchor drift — exact generated context below.",
             "Use this to fix scripts/apply-ferrite-nms.py anchors or to",
             "hand-write 0315-Ferrite-FastMap.patch. See FERRITE-NMS-CI.md.", ""]
    for path, methods in [
            (holder, ["setValueInternal", "initializeNeighbors",
                      "initializeNeighbours"]),
            (definition, ["createMultiPropertyStates",
                          "createSinglePropertyStates",
                          "StateDefinition"])]:
        lines.append(f"===== {path} =====")
        if path and path.is_file():
            src = path.read_text()
            for line in src.splitlines():
                if re.search(r"owner;|propertyKeys|neighbors|neighbours|values;|"
                    r"isSingletonState", line):
                    lines.append(line)
            for name in methods:
                span = method_span(src, name)
                lines.append(f"--- {name} ---")
                lines.append(src[span[0]:span[1]] if span else "NOT FOUND")
        else:
            lines.append("FILE NOT FOUND")
        lines.append("")
    out.write_text("\n".join(lines))
    return out


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    check = "--check" in argv
    leaf = pathlib.Path(args[0] if args else ".").resolve()
    holder, definition = find_sources(leaf)
    if not holder:
        ctx = dump_context(None, None, leaf)
        print(f"generated StateHolder/StateDefinition not found under {leaf}; "
              f"context: {ctx}", file=sys.stderr)
        return 2
    print(f"StateHolder:     {holder}")
    print(f"StateDefinition: {definition}")
    try:
        new_holder = edit_holder(holder.read_text())
        new_definition = edit_definition(definition.read_text())
    except Drift as e:
        ctx = dump_context(holder, definition, leaf)
        print(f"ANCHOR DRIFT: {e}\ncontext dumped: {ctx}", file=sys.stderr)
        # Also print it: the runner file is gone after the job, and
        # CI #69 logs showed only the path, hiding the real shape.
        print(ctx.read_text()[:6000], file=sys.stderr)
        return 2
    already = (MARKER in holder.read_text()
               and MARKER in definition.read_text())
    if check:
        print("check OK: anchors match" + (" (already applied)" if already else ""))
        return 0
    holder.write_text(new_holder)
    definition.write_text(new_definition)
    print("Ferrite NMS hook " + ("already applied (idempotent)" if already
                                 else "applied to generated sources"))
    print("Next: createPaperclipJar; boot with -Dpatatas.ferrite-fastmap=true "
          "for flag-on A/B (BENCHMARK.md). Durable patch: commit inside "
          "Leaf-Server + ./gradlew rebuildPatches -> 0315 patch.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
