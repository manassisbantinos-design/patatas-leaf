package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: Krypton network config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Handler wired in CI (Connection hook, PLAY only). Join/Bedrock smoke tests gate enabling.
public class KryptonNetwork extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".krypton";
    }

    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "Krypton network flush consolidation (Patatas Leaf). Batches small packets only; compression policy is prototype+tests only, not wired into the handler yet. Default off until A/B benchmarked with players.");
        org.dreeam.leaf.krypton.KryptonConfig.setEnabled(enabled);
    }
}
