package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: C2ME chunk-threading config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. NOT WIRED into Moonrise chunk engine; enabled is a no-op (warn logged).
public class C2me extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".c2me";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "C2ME chunk threading delta (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock Moonrise chunk system). Do not enable expecting a gain until delta wiring + audit gates land.");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.c2me.enabled=true but C2ME is not wired into the Moonrise chunk engine yet; ignoring, stock chunk system stays active.");
        }
    }
}
