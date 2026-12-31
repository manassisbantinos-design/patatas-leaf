package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: ModernFix subset config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. PARTIALLY wired: only Done hook runs; enabled currently effectively no-op.
public class ModernFixSubset extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".modernfix";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "ModernFix server subset (Patatas Leaf). PARTIALLY WIRED: only the Done hook runs; no deferrable-task, reload-cache or trim-hook call sites yet, so enabled=true is currently effectively a no-op. Default off until those land and A/B is benchmarked.");
        org.dreeam.leaf.modernfix.ModernFixConfig.setEnabled(enabled);
    }
}
