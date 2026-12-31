package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: Noisium worldgen config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. NOT WIRED into worldgen; enabled is a no-op (warn logged), seed-parity gated.
public class Noisium extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".noisium";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "Noisium worldgen noise (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock worldgen). Do not enable expecting a gain until worldgen wiring + seed-parity proof land.");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.noisium.enabled=true but Noisium is not wired into worldgen yet; ignoring, stock worldgen stays active.");
        }
    }
}
