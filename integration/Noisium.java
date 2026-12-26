package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.slf4j.LoggerFactory;

// Patatas Leaf: Noisium worldgen config (default off, seed-parity gated).
// Auto-discovered by LeafConfig package scan. NOT WIRED into
// worldgen yet: nothing consumes `enabled`, and the prototype gate
// (NoisiumConfig.effectiveEnabled = enabled AND parityVerified) is
// never consulted in production. Setting
// performance.noisium.enabled=true is currently a NO-OP (stock
// worldgen, warn logged on load). Wiring still missing: apply the
// patches/0006 draft hunks (context-regen on 26.1.2) branching on
// effectiveEnabled(), after seed parity vs the real Leaf sampler.
// See SCALABLELUX-NOISIUM-THREADTWEAK.md.
public class Noisium extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".noisium";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                Noisium worldgen noise (Patatas Leaf).
                NOT WIRED YET: default off, and enabled=true currently
                does nothing (stock worldgen). Do not enable expecting
                a gain until the worldgen wiring + seed-parity proof
                land.""",
            """
                Noisium 世界生成噪声 (Patatas Leaf)。
                尚未接入:默认关闭,enabled=true 目前无任何效果(原版世界生成)。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        if (enabled) {
            LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.noisium.enabled=true but Noisium is not wired into worldgen yet; ignoring, stock worldgen stays active.");
        }
    }
}
