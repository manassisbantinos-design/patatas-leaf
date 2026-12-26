package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.slf4j.LoggerFactory;

// Patatas Leaf: ScalableLux parallel lighting config (default off).
// Auto-discovered by LeafConfig package scan. NOT WIRED into the
// light engine yet: nothing consumes `enabled`, and the prototype
// gate (ScalableLuxConfig.effectiveEnabled = enabled AND
// formatCompatVerified) is never consulted in production. Setting
// performance.scalable-lux.enabled=true is currently a NO-OP
// (stock Starlight/Moonrise lighting, warn logged on load).
// Wiring still missing: route light-task submission through
// ParallelLightScheduler lanes only when effectiveEnabled(), after
// format-compat + flag-on-world-loads-stock proof. See
// SCALABLELUX-NOISIUM-THREADTWEAK.md and patches/0005 (draft).
public class ScalableLux extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".scalable-lux";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                ScalableLux parallel lighting (Patatas Leaf).
                NOT WIRED YET: default off, and enabled=true currently
                does nothing (stock lighting). Do not enable expecting
                a gain until the light-engine wiring + format-compat
                proof land.""",
            """
                ScalableLux 并行光照 (Patatas Leaf)。
                尚未接入:默认关闭,enabled=true 目前无任何效果(原版光照)。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        if (enabled) {
            LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.scalable-lux.enabled=true but ScalableLux is not wired into the light engine yet; ignoring, stock lighting stays active.");
        }
    }
}
