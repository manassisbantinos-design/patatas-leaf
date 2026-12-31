package org.dreeam.leaf.patatas;

// Patatas Paper 26.4.1 (own fork from Paper beta, NOT Leaf: Leaf
// upstream has no ver/26.4.1 branch, checked 2026-12-31).
// Paper has no Leaf config API, so boosts are gated by system
// properties, all default OFF = stock Paper behaviour:
//   -Dpatatas.ferrite-fastmap=true (also engages FastMap hook)
//   -Dpatatas.boost.<name>=true for the other modules.
// Leaf optimizations ported by scripts/apply-leaf-opts-paper.py
// are always-on micro-opts (same as in Leaf), documented in
// PATATAS-PAPER-2641.md with attribution.
public final class PatatasPaperConfig {
    private PatatasPaperConfig() {}

    public static boolean boost(String name) {
        return Boolean.getBoolean("patatas.boost." + name);
    }

    /** Apply property gates to every boost config. Call once at boot. */
    public static void apply() {
        org.dreeam.leaf.ferrite.FerriteConfig.setFastMapEnabled(
            Boolean.getBoolean("patatas.ferrite-fastmap"));
        // Only configs with a runtime setter; threadtweak/noisium/
        // scalablelux/c2me/lithium stay default-off in Paper build
        // (no Leaf config loader to flip them) until wired.
        org.dreeam.leaf.krypton.KryptonConfig.setEnabled(boost("krypton"));
        org.dreeam.leaf.modernfix.ModernFixConfig.setEnabled(boost("modernfix"));
        org.dreeam.leaf.alltheleaks.LeakGuardConfig.setEnabled(boost("alltheleaks"));
        org.slf4j.LoggerFactory.getLogger("PatatasPaper").info(
            "Patatas Paper 26.4.1: Ferrite+boosts inside (default off), "
            + "ported Leaf micro-opts applied at build time");
    }
}
