#!/usr/bin/env python3
"""Port selected Leaf 26.3 micro-optimizations into generated Paper
26.4.1 sources (after applyAllPatches, before createPaperclipJar).

Leaf patches are MIT unless header says otherwise (Leaf LICENSE.md);
ported items keep Leaf attribution comments. Only self-contained
patches with no Leaf config/API dependency are ported here; the
rest are documented skipped in PATATAS-PAPER-2641.md. Each edit is
anchor-based: applied / already / SKIPPED (anchor drift) is printed,
never silently claimed. Exit 0 if at least half applied.
"""
import pathlib, sys

# (leaf patch, file rel to minecraft sources, old, new)
EDITS = [
 ("0288 Short-circuit isOnFire", "net/minecraft/world/entity/Entity.java",
  "        boolean isClientSide = this.level() != null && this.level().isClientSide();\n        return !this.fireImmune() && (this.remainingFireTicks > 0 || isClientSide && this.getSharedFlag(FLAG_ONFIRE));",
  "        return this.remainingFireTicks > 0 && !this.fireImmune(); // Leaf - Short-circuit isOnFire checks (ported, Patatas Paper)"),
 ("0297 Avoid registry lookup random tick", "net/minecraft/world/level/block/SpreadingSnowyBlock.java",
  "Registry<Block> blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);",
  "Registry<Block> blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK; // Leaf - avoid registry access lookup (ported)"),
 ("0298 Skip GenericGameEvent no listeners", "net/minecraft/world/level/gameevent/GameEventDispatcher.java",
  "        // CraftBukkit start\n        org.bukkit.event.world.GenericGameEvent apiEvent",
  "        if (org.bukkit.event.world.GenericGameEvent.getHandlerList().getRegisteredListeners().length != 0) { // Leaf - skip if no listeners (ported)\n        // CraftBukkit start\n        org.bukkit.event.world.GenericGameEvent apiEvent"),
 ("0250 Only update frozen ticks if changed", "net/minecraft/world/entity/LivingEntity.java",
  "                this.setTicksFrozen(Math.max(0, this.getTicksFrozen() - 2));",
  "                int pf = this.getTicksFrozen(); int nf = Math.max(0, pf - 2); if (pf != nf) this.setTicksFrozen(nf); // Leaf - only update frozen ticks if changed (ported)"),
 ("0277 Skip item merge full stacks (partial)", "net/minecraft/world/entity/item/ItemEntity.java",
  "                if (entity.isMergable()) {",
  "                if (this.isRemoved() || this.getItem().getCount() >= this.getItem().getMaxStackSize()) break; // Leaf - skip merge full stacks (ported partial)\n                if (entity.isMergable()) {"),
]
# 0298 needs closing brace after CraftBukkit end in same file
CLOSERS = [
 ("0298 closer", "net/minecraft/world/level/gameevent/GameEventDispatcher.java",
  "        radius = apiEvent.getRadius();\n        // CraftBukkit end",
  "        radius = apiEvent.getRadius();\n        // CraftBukkit end\n        } // Leaf - skip if no listeners (ported)"),
]

def find_root(paper):
    for root in ("paper-server/src/minecraft/java", "paper-server/src/main/java"):
        if (paper / root / "net/minecraft/world/entity/Entity.java").is_file():
            return paper / root
    hits = [p for p in paper.rglob("Entity.java")
            if "net/minecraft/world/entity" in str(p) and "patches" not in p.parts]
    return hits[0].parents[4] if hits else None

def main():
    paper = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".")
    root = find_root(paper)
    if root is None:
        print("SKIPPED all: generated minecraft sources not found"); return 1
    applied = skipped = 0
    for name, rel, old, new in EDITS + CLOSERS:
        f = root / rel
        if not f.is_file():
            print(f"SKIPPED {name}: no {rel}"); skipped += 1; continue
        src = f.read_text()
        if "Leaf -" in src and new.split("// Leaf")[0].strip()[:40] in src:
            print(f"ALREADY {name}"); applied += 1; continue
        if old not in src:
            print(f"SKIPPED {name}: anchor drift in {rel}"); skipped += 1; continue
        f.write_text(src.replace(old, new, 1))
        print(f"APPLIED {name}"); applied += 1
    print(f"Leaf opts ported: {applied} applied, {skipped} skipped")
    return 0 if applied >= 3 else 1

if __name__ == "__main__":
    sys.exit(main())
