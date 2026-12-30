package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: C2ME chunk-threading config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. NOT WIRED into Moonrise chunk engine; enabled is a no-op (warn logged).
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "c2me")
public class C2me extends ConfigModule {

    public static boolean enabled = false;


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "C2ME chunk threading delta (Patatas Leaf). NOT WIRED YET: default off, and enabled=true currently does nothing (stock Moonrise chunk system). Do not enable expecting a gain until delta wiring + audit gates land.");
        if (enabled) {
            org.slf4j.LoggerFactory.getLogger("PatatasLeaf").warn(
                "performance.c2me.enabled=true but C2ME is not wired into the Moonrise chunk engine yet; ignoring, stock chunk system stays active.");
        }
    }
}
