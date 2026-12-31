package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: AllTheLeaks guard config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. PARTIALLY wired: enabled only caps NodeEvaluatorCache return pool; clear-on-unload/soak not wired.
public class AllTheLeaksGuard extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".alltheleaks";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "AllTheLeaks guard (Patatas Leaf). Default off. enabled=true currently only caps the NodeEvaluator return pool; clear-on-unload and soak leak detection are not wired yet. Benchmark/soak before enabling.");
        org.dreeam.leaf.alltheleaks.LeakGuardConfig.setEnabled(enabled);
    }
}
