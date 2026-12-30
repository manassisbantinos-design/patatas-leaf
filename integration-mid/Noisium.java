package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Noisium worldgen config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. NOT WIRED into worldgen; enabled is a no-op (warn logged), seed-parity gated.
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "noisium")
public class Noisium extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "Noisium worldgen noise (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock worldgen). Do not enable expecting a gain until worldgen wiring + seed-parity proof land.");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.noisium.enabled=true but Noisium is not wired into worldgen yet; ignoring, stock worldgen stays active.");
        }
    }
}
