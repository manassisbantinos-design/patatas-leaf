#!/usr/bin/env python3
"""Detect new Leaf upstream version branches (e.g. ver/26.4.1).

Known matrix versions are in KNOWN. Any ver/* branch not in KNOWN is
reported as NEW so hourly automation can add it to the CI matrix
(instead of plain 26.4, use 26.4.1) with FerriteCore + all boosts.
Exit 0 always when ls-remote succeeds; prints machine-readable lines.
"""
import json, subprocess, sys, urllib.request
KNOWN = {"26.3","26.2","26.1.2","1.21.11","1.21.8","1.21.7","1.21.6","1.21.5","1.21.4"}
PENDING = {"26.4.1"}  # Minecraft out, Leaf branch not yet (2026-12-31)
def main():
    out = subprocess.run(["git","ls-remote","--heads",
        "https://github.com/Winds-Studio/Leaf.git","ver/*"],
        capture_output=True, text=True, timeout=60)
    if out.returncode != 0:
        print("ERROR ls-remote failed:", out.stderr.strip()[:300]); return 1
    branches = sorted({l.split("refs/heads/ver/")[-1].strip()
                       for l in out.stdout.splitlines() if "refs/heads/ver/" in l})
    print("UPSTREAM", ",".join(branches))
    for v in sorted(PENDING):
        print(("READY " if v in branches else "PENDING ") + v)
    def key(v):
        return tuple(int(p) if p.isdigit() else 0 for p in v.split("."))
    newest_known = max(key(v) for v in KNOWN)
    for v in branches:
        if v not in KNOWN and key(v) > newest_known:
            print("NEW", v)
    # Mojang + Paper: a Minecraft release newer than the known
    # matrix (incl. PENDING) is NEW-MC even before Leaf branches.
    newest_all = max(newest_known, max(key(v) for v in PENDING))
    def fetch_json(url):
        req = urllib.request.Request(url, headers={"User-Agent": "patatas-leaf-upstream-check"})
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode("utf-8"))
    try:
        man = fetch_json("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")
        latest = man["latest"]["release"]
        print("MOJANG-LATEST", latest)
        if key(latest) > newest_all:
            print("NEW-MC", latest)
    except Exception as e:
        print("MOJANG-ERROR", str(e)[:200])
    try:
        paper = fetch_json("https://fill.papermc.io/v3/projects/paper")
        flat = []
        for group in paper.get("versions", {}).values():
            flat.extend(group if isinstance(group, list) else [])
        versions = [v for v in flat if all(p.isdigit() for p in v.split("."))]
        if versions:
            newest_paper = max(versions, key=key)
            print("PAPER-NEWEST", newest_paper)
            if key(newest_paper) > newest_all:
                print("NEW-PAPER", newest_paper)
    except Exception as e:
        print("PAPER-ERROR", str(e)[:200])
    return 0
if __name__ == "__main__":
    sys.exit(main())
