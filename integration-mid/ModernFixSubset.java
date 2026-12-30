package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: ModernFix subset config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. PARTIALLY wired: only Done hook runs; enabled currently effectively no-op.
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "modernfix")
public class ModernFixSubset extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "ModernFix server subset (Patatas Leaf). PARTIALLY WIRED: only the Done hook runs; no deferrable-task, reload-cache or trim-hook call sites yet, so enabled=true is currently effectively a no-op. Default off until those land and A/B is benchmarked.");
        org.dreeam.leaf.modernfix.ModernFixConfig.setEnabled(enabled);
    }
}
