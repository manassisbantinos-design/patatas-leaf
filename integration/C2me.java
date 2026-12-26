package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.slf4j.LoggerFactory;

// Patatas Leaf: C2ME chunk-threading config (default off, gated).
// Auto-discovered by LeafConfig package scan. NOT WIRED into the
// Moonrise chunk engine yet: nothing consumes `enabled`, and the
// prototype gate (C2meConfig.effectiveEnabled = enabled AND
// benchmarkProven AND seedParityVerified AND corruptionSoakPassed)
// is never consulted in production. Setting
// performance.c2me.enabled=true is currently a NO-OP (stock
// Moonrise chunk system, warn logged on load).
// Wiring still missing: apply patches/0004 delta hunks (context-
// regen on 26.1.2) branching on effectiveEnabled(), only after
// the audit gates pass (benchmark bottleneck proof, seed parity,
// corruption soak, Ferrite/Krypton measured first). Moonrise
// already does async chunk work; delta = per-chunk parallel
// worldgen stages only, never a second chunk engine.
// See C2ME-MOONRISE-AUDIT.md and patches/0004 (draft).
public class C2me extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".c2me";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                C2ME chunk threading delta (Patatas Leaf).
                NOT WIRED YET: default off, and enabled=true currently
                does nothing (stock Moonrise chunk system). Do not
                enable expecting a gain until the delta wiring + audit
                gates (benchmark, seed parity, corruption soak) land.""",
            """
                C2ME 区块线程增量 (Patatas Leaf)。
                尚未接入:默认关闭,enabled=true 目前无任何效果(原版 Moonrise 区块系统)。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        if (enabled) {
            LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.c2me.enabled=true but C2ME is not wired into the Moonrise chunk engine yet; ignoring, stock chunk system stays active.");
        }
    }
}
