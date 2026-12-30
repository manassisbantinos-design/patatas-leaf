package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: chunk policy config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. Master AND per-policy switch both on = active (fail-closed). NOT WIRED into engine yet: flags are a no-op until callers land + phone A/B.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "chunk", comments = {
    """Chunk policies (Patatas Leaf). Default off = stock. Master enabled AND the per-policy switch must both be on. NOT wired into the engine yet (caller seam ChunkPolicyCaller exists, no anchor): flags are currently a no-op until callers land and pass phone A/B. Benchmark before enabling."""
})
public class ChunkPolicies implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;

    @ConfigInfo(name = "simulation-governor.enabled")
    public static boolean simulationGovernor = false;

    @ConfigInfo(name = "send-throttle.enabled")
    public static boolean sendThrottle = false;

    @ConfigInfo(name = "send-throttle.cap")
    public static int sendThrottleCap = 0; // 0 = policy default when active

    @ConfigInfo(name = "autosave-stagger.enabled")
    public static boolean autosaveStagger = false;

    @ConfigInfo(name = "thermal-shed.enabled")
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
        // Numeric guard: negative/huge cap -> 0 = policy default.
        if (sendThrottleCap < 0 || sendThrottleCap > 10000)
            sendThrottleCap = 0;
    }
}
