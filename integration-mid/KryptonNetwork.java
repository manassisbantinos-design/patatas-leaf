package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Krypton network config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Handler wired in CI (Connection hook, PLAY only). Join/Bedrock smoke tests gate enabling.
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "krypton")
public class KryptonNetwork extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "Krypton network flush consolidation (Patatas Leaf). Batches small packets only; compression policy is prototype+tests only, not wired into the handler yet. Default off until A/B benchmarked with players.");
        org.dreeam.leaf.krypton.KryptonConfig.setEnabled(enabled);
    }
}
