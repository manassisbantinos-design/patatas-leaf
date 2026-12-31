package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: chunk policy config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Master AND per-policy switch both on = active (fail-closed). NOT WIRED into engine yet: flags are a no-op until callers land + phone A/B.
public class ChunkPolicies extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".chunk";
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
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "Chunk policies (Patatas Leaf). Default off = stock. Master enabled AND the per-policy switch must both be on. NOT wired into the engine yet (caller seam ChunkPolicyCaller exists, no anchor): flags are currently a no-op until callers land and pass phone A/B. Benchmark before enabling.");
        simulationGovernor = globalConfig.getBoolean(basePath() + ".simulation-governor.enabled", simulationGovernor);
        sendThrottle = globalConfig.getBoolean(basePath() + ".send-throttle.enabled", sendThrottle);
        sendThrottleCap = globalConfig.getInt(basePath() + ".send-throttle.cap", sendThrottleCap);
        autosaveStagger = globalConfig.getBoolean(basePath() + ".autosave-stagger.enabled", autosaveStagger);
        thermalShed = globalConfig.getBoolean(basePath() + ".thermal-shed.enabled", thermalShed);
        // Numeric guard: negative/huge cap -> 0 = policy default.
        if (sendThrottleCap < 0 || sendThrottleCap > 10000)
            sendThrottleCap = 0;
    }
}
