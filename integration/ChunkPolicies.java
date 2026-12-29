package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;

// Patatas Leaf: chunk policy config (default off = stock).
// Auto-discovered by LeafConfig package scan. Base path
// performance.chunk matches the KEY constants in
// org.dreeam.leaf.chunk (simulation-governor, send-throttle,
// autosave-stagger, thermal-shed). Master switch AND per-policy
// switch must both be on for a policy to count as active
// (fail-closed: either one off = stock behaviour).
// NOT WIRED YET: no engine anchor reads these flags; the
// policies + ChunkPolicyCaller seam (owns governor counters,
// cooldown, thermal level; combines caps by min, fail-closed)
// only compile into the jar via scripts/integrate-into-leaf.sh.
// Turning a flag on today is a no-op. An anchor (1 Hz MSPT p95
// sampler + battery temperature source + apply simulation
// distance; chunk-send and autosave sites) still needs verified
// anchors in generated sources plus Honor 8X A/B before any
// default changes. No gain claimed.
public class ChunkPolicies extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".chunk";
    }

    public static boolean enabled = false;
    public static boolean simulationGovernor = false;
    public static boolean sendThrottle = false;
    public static int sendThrottleCap = 0; // 0 = policy default when active
    public static boolean autosaveStagger = false;
    public static boolean thermalShed = false;

    public static boolean simulationGovernorActive() {
        return enabled && simulationGovernor;
    }

    public static boolean sendThrottleActive() {
        return enabled && sendThrottle;
    }

    public static boolean autosaveStaggerActive() {
        return enabled && autosaveStagger;
    }

    public static boolean thermalShedActive() {
        return enabled && thermalShed;
    }

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                Chunk policies (Patatas Leaf). Default off = stock.
                Master enabled AND the per-policy switch must both
                be on. NOT wired into the engine yet (caller seam
                ChunkPolicyCaller exists, no anchor): flags are
                currently a no-op until callers land and pass
                phone A/B. Benchmark before enabling.""",
            """
                Chunk 策略 (Patatas Leaf)。默认关闭=原版行为。
                必须同时开启主开关与单项开关。目前尚未接入引擎:
                在调用方落地并通过手机 A/B 前,开关无效果。
                启用前请先做基准测试。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        simulationGovernor = config.getBoolean(
            getBasePath() + ".simulation-governor.enabled", simulationGovernor);
        sendThrottle = config.getBoolean(
            getBasePath() + ".send-throttle.enabled", sendThrottle);
        sendThrottleCap = config.getInt(
            getBasePath() + ".send-throttle.cap", sendThrottleCap);
        // Numeric guard: negative/huge cap -> 0 = policy default.
        if (sendThrottleCap < 0 || sendThrottleCap > 10000)
            sendThrottleCap = 0;
        autosaveStagger = config.getBoolean(
            getBasePath() + ".autosave-stagger.enabled", autosaveStagger);
        thermalShed = config.getBoolean(
            getBasePath() + ".thermal-shed.enabled", thermalShed);
    }
}
