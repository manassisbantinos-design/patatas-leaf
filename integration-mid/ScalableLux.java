package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: ScalableLux lighting config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. NOT WIRED into light engine; enabled is a no-op (warn logged).
public class ScalableLux extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".scalable-lux";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "ScalableLux parallel lighting (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock lighting). Do not enable expecting a gain until light-engine wiring + format-compat proof land.");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.scalable-lux.enabled=true but ScalableLux is not wired into the light engine yet; ignoring, stock lighting stays active.");
        }
    }
}
